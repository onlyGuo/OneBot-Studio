package ink.icoding.onebot.qqgui.bot;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import ink.icoding.onebot.qqgui.persistence.entity.BotConversation;
import ink.icoding.onebot.qqgui.persistence.entity.BotEventLog;
import ink.icoding.onebot.qqgui.persistence.entity.BotMessage;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConfigMapper;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConversationMapper;
import ink.icoding.onebot.qqgui.persistence.mapper.BotEventLogMapper;
import ink.icoding.onebot.qqgui.persistence.mapper.BotMessageMapper;
import ink.icoding.smartmybatis.entity.expression.Where;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class BotEventPersistenceService {
    private final BotConfigMapper botMapper;
    private final BotConversationMapper conversationMapper;
    private final BotMessageMapper messageMapper;
    private final BotEventLogMapper eventMapper;
    private final ObjectMapper json = new ObjectMapper();
    private final Object persistenceLock = new Object();

    public BotEventPersistenceService(BotConfigMapper botMapper, BotConversationMapper conversationMapper,
                                      BotMessageMapper messageMapper, BotEventLogMapper eventMapper) {
        this.botMapper = botMapper;
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.eventMapper = eventMapper;
    }

    @Transactional
    public void persistEvent(long botId, Map<String, Object> rawEvent) {
        synchronized (persistenceLock) {
            long now = System.currentTimeMillis();
            String postType = text(rawEvent.get("post_type"));
            BotEventLog event = new BotEventLog();
            event.setBotId(botId);
            event.setPostType(blankTo(postType, "unknown"));
            event.setDetailType(detailType(rawEvent));
            event.setRawJson(writeJson(rawEvent));
            event.setOccurredAt(eventTime(rawEvent, now));
            event.setCreatedAt(now);
            eventMapper.insert(event);

            if ("notice".equals(postType)
                    && ("group_recall".equals(text(rawEvent.get("notice_type")))
                    || "friend_recall".equals(text(rawEvent.get("notice_type"))))) {
                long recalledMessageId = number(rawEvent.get("message_id"), 0L);
                if (recalledMessageId != 0) messageMapper.markRecalled(botId, recalledMessageId);
            }
            if (("message".equals(postType) || "message_sent".equals(postType))
                    && rawEvent.containsKey("message")) {
                persistProtocolMessage(botId, rawEvent, now);
            }
        }
    }

    @Transactional
    public BotMessage persistOutgoing(long botId, String conversationType, long targetId, long senderId,
                                      long protocolMessageId, List<Map<String, Object>> segments) {
        synchronized (persistenceLock) {
            long now = System.currentTimeMillis();
            BotMessage duplicate = findProtocolMessage(botId, protocolMessageId);
            if (duplicate != null) return duplicate;
            BotConversation conversation = upsertConversation(botId, conversationType, targetId, null, null,
                    summarizeSegments(segments), now, false);
            BotMessage message = new BotMessage();
            message.setBotId(botId);
            message.setConversationId(conversation.getId());
            message.setProtocolMessageId(protocolMessageId);
            message.setDirection("out");
            message.setConversationType(conversationType);
            message.setTargetId(targetId);
            message.setSenderId(senderId);
            message.setSenderName("Bot");
            message.setRawMessage(extractText(segments));
            message.setSegmentsJson(writeJson(segments));
            message.setRawEventJson(null);
            message.setRecalled(false);
            message.setSentAt(now);
            message.setCreatedAt(now);
            messageMapper.insert(message);
            botMapper.updateLastMessageAt(botId, now, now);
            return message;
        }
    }

    private void persistProtocolMessage(long botId, Map<String, Object> raw, long now) {
        long protocolMessageId = number(raw.get("message_id"), 0L);
        if (protocolMessageId != 0 && findProtocolMessage(botId, protocolMessageId) != null) return;
        String conversationType = "group".equals(text(raw.get("message_type"))) ? "group" : "private";
        long topLevelUserId = number(raw.get("user_id"), 0L);
        long selfId = number(raw.get("self_id"), 0L);
        Map<String, Object> sender = map(raw.get("sender"));
        long nestedSenderId = number(sender.get("user_id"), 0L);
        boolean outgoing = "message_sent".equals(text(raw.get("post_type")))
                || (selfId != 0 && (nestedSenderId == selfId || topLevelUserId == selfId));
        long senderId = nestedSenderId != 0 ? nestedSenderId : (outgoing && selfId != 0 ? selfId : topLevelUserId);
        long targetId;
        if ("group".equals(conversationType)) {
            targetId = number(raw.get("group_id"), 0L);
        } else {
            long explicitPeer = number(first(raw.get("target_id"), raw.get("peer_id")), 0L);
            if (explicitPeer != 0 && explicitPeer != selfId) targetId = explicitPeer;
            else if (topLevelUserId != 0 && topLevelUserId != selfId) targetId = topLevelUserId;
            else if (nestedSenderId != 0 && nestedSenderId != selfId) targetId = nestedSenderId;
            else targetId = 0;
        }
        if (targetId == 0) return;
        List<Map<String, Object>> segments = segments(raw.get("message"));
        String rawMessage = blankTo(text(raw.get("raw_message")), extractText(segments));
        String senderName = firstNonBlank(text(sender.get("card")), text(sender.get("nickname")),
                senderId == 0 ? null : Long.toString(senderId));
        String title = "group".equals(conversationType)
                ? firstNonBlank(text(raw.get("group_name")), "群 " + targetId)
                : (outgoing ? null : senderName);
        String avatar = "group".equals(conversationType)
                ? "https://p.qlogo.cn/gh/" + targetId + "/" + targetId + "/100/"
                : "https://q1.qlogo.cn/g?b=qq&nk=" + targetId + "&s=100";
        long sentAt = eventTime(raw, now);
        BotConversation conversation = upsertConversation(botId, conversationType, targetId, title, avatar,
                blankTo(rawMessage, summarizeSegments(segments)), sentAt, !outgoing);

        BotMessage message = new BotMessage();
        message.setBotId(botId);
        message.setConversationId(conversation.getId());
        message.setProtocolMessageId(protocolMessageId == 0 ? null : protocolMessageId);
        message.setDirection(outgoing ? "out" : "in");
        message.setConversationType(conversationType);
        message.setTargetId(targetId);
        message.setSenderId(senderId == 0 ? null : senderId);
        message.setSenderName(senderName);
        message.setRawMessage(rawMessage);
        message.setSegmentsJson(writeJson(segments));
        message.setRawEventJson(writeJson(raw));
        message.setRecalled(false);
        message.setSentAt(sentAt);
        message.setCreatedAt(now);
        messageMapper.insert(message);
        botMapper.updateLastMessageAt(botId, sentAt, now);
    }

    private BotConversation upsertConversation(long botId, String type, long targetId, String title,
                                               String avatar, String summary, long messageAt,
                                               boolean incrementUnread) {
        Where where = Where.where(BotConversation::getBotId).eq(botId)
                .and(BotConversation::getConversationType).eq(type)
                .and(BotConversation::getTargetId).eq(targetId);
        BotConversation conversation = conversationMapper.selectFirst(where);
        long now = System.currentTimeMillis();
        if (conversation == null) {
            conversation = new BotConversation();
            conversation.setBotId(botId);
            conversation.setConversationType(type);
            conversation.setTargetId(targetId);
            conversation.setTitle(firstNonBlank(title, ("group".equals(type) ? "群 " : "QQ ") + targetId));
            conversation.setAvatarUrl(avatar);
            conversation.setLastMessageSummary(summary);
            conversation.setLastMessageAt(messageAt);
            conversation.setUnreadCount(incrementUnread ? 1 : 0);
            conversation.setCreatedAt(now);
            conversation.setUpdatedAt(now);
            conversationMapper.insert(conversation);
        } else {
            if (title != null && !title.isBlank()) conversation.setTitle(title);
            if (avatar != null && !avatar.isBlank()) conversation.setAvatarUrl(avatar);
            conversation.setLastMessageSummary(summary);
            conversation.setLastMessageAt(messageAt);
            int unread = conversation.getUnreadCount() == null ? 0 : conversation.getUnreadCount();
            if (incrementUnread && unread < Integer.MAX_VALUE) unread++;
            conversation.setUnreadCount(unread);
            conversation.setUpdatedAt(now);
            conversationMapper.updateById(conversation);
        }
        return conversation;
    }

    private BotMessage findProtocolMessage(long botId, long protocolMessageId) {
        if (protocolMessageId == 0) return null;
        return messageMapper.selectFirst(Where.where(BotMessage::getBotId).eq(botId)
                .and(BotMessage::getProtocolMessageId).eq(protocolMessageId));
    }

    private long eventTime(Map<String, Object> raw, long fallback) {
        long seconds = number(raw.get("time"), 0L);
        return seconds <= 0 ? fallback : seconds * 1000L;
    }

    private String detailType(Map<String, Object> raw) {
        for (String key : List.of("message_type", "notice_type", "request_type", "meta_event_type")) {
            String value = text(raw.get(key));
            if (!value.isBlank()) return value;
        }
        return "unknown";
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> source ? (Map<String, Object>) source : Map.of();
    }

    private List<Map<String, Object>> segments(Object value) {
        if (value instanceof List<?> list) {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object item : list) result.add(new LinkedHashMap<>(map(item)));
            return result;
        }
        if (value == null) return List.of();
        return List.of(Map.of("type", "text", "data", Map.of("text", text(value))));
    }

    private String summarizeSegments(List<Map<String, Object>> segments) {
        String text = extractText(segments);
        if (!text.isBlank()) return text;
        StringBuilder result = new StringBuilder();
        for (Map<String, Object> segment : segments) {
            String type = text(segment.get("type"));
            result.append(switch (type) {
                case "image" -> "[图片]";
                case "record" -> "[语音]";
                case "video" -> "[视频]";
                case "file" -> "[文件]";
                case "face" -> "[表情]";
                case "at" -> "[@]";
                default -> type.isBlank() ? "[消息]" : "[" + type + "]";
            });
        }
        return result.isEmpty() ? "[消息]" : result.toString();
    }

    private String extractText(List<Map<String, Object>> segments) {
        StringBuilder result = new StringBuilder();
        for (Map<String, Object> segment : segments) {
            if (!"text".equals(text(segment.get("type")))) continue;
            result.append(text(map(segment.get("data")).get("text")));
        }
        return result.toString();
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("无法序列化 OneBot 数据", exception);
        }
    }

    private long number(Object value, long fallback) {
        if (value instanceof Number number) return number.longValue();
        try {
            return value == null ? fallback : Long.parseLong(value.toString());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private Object first(Object first, Object second) {
        return first != null ? first : second;
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) if (value != null && !value.isBlank()) return value;
        return "";
    }
}
