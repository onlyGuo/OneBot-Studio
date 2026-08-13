package ink.icoding.onebot.qqgui.bot;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ink.icoding.onebot4j.OneBotClient;
import ink.icoding.onebot4j.model.MessageReceipt;
import ink.icoding.onebot4j.model.MessageSegment;
import ink.icoding.onebot.qqgui.api.ApiException;
import ink.icoding.onebot.qqgui.persistence.entity.BotConfig;
import ink.icoding.onebot.qqgui.persistence.entity.BotConversation;
import ink.icoding.onebot.qqgui.persistence.entity.BotMessage;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConfigMapper;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConversationMapper;
import ink.icoding.onebot.qqgui.persistence.mapper.BotMessageMapper;
import ink.icoding.onebot.qqgui.realtime.LiveEventBus;
import ink.icoding.smartmybatis.entity.expression.Where;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

@Service
public class BotChatService {
    private static final Pattern SEGMENT_TYPE = Pattern.compile("[A-Za-z0-9_.:-]{1,64}");
    private static final Pattern ACTION_NAME = Pattern.compile("[A-Za-z0-9_.:-]{1,128}");

    private final BotConfigMapper botMapper;
    private final BotConversationMapper conversationMapper;
    private final BotMessageMapper messageMapper;
    private final BotRuntimeManager runtimeManager;
    private final BotEventPersistenceService persistence;
    private final LiveEventBus liveEventBus;
    private final ObjectMapper json = new ObjectMapper();

    public BotChatService(BotConfigMapper botMapper, BotConversationMapper conversationMapper,
                          BotMessageMapper messageMapper, BotRuntimeManager runtimeManager,
                          BotEventPersistenceService persistence, LiveEventBus liveEventBus) {
        this.botMapper = botMapper;
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.runtimeManager = runtimeManager;
        this.persistence = persistence;
        this.liveEventBus = liveEventBus;
    }

    public List<ConversationView> conversations(long botId, String type, int limit) {
        requireBot(botId);
        int boundedLimit = bounded(limit, 1, 500, 200);
        String normalizedType = type == null || type.isBlank() ? null : normalizeType(type);
        Where where = Where.where(BotConversation::getBotId).eq(botId)
                .ifAnd(BotConversation::getConversationType).eq(normalizedType)
                .orderBy(BotConversation::getLastMessageAt).desc()
                .orderBy(BotConversation::getId).desc()
                .limit(boundedLimit);
        return conversationMapper.select(where).stream().map(this::conversationView).toList();
    }

    public List<Map<String, Object>> friends(long botId) throws Exception {
        requireBot(botId);
        List<Map<String, Object>> rows = actionRows(botId, "get_friend_list", Map.of());
        Map<Long, BotConversation> conversations = conversationsByTarget(botId, "private");
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            long id = number(first(row.get("user_id"), row.get("id")), 0);
            if (id == 0) continue;
            BotConversation conversation = conversations.get(id);
            LinkedHashMap<String, Object> item = new LinkedHashMap<>(row);
            String nickname = text(row.get("nickname"));
            String remark = text(row.get("remark"));
            item.put("id", id);
            item.put("userId", id);
            item.put("name", firstNonBlank(remark, nickname, Long.toString(id)));
            item.put("nickname", nickname);
            item.put("remark", remark);
            item.put("groupId", number(first(row.get("category_id"), row.get("group_id")), 0));
            item.put("groupName", firstNonBlank(text(first(row.get("category_name"), row.get("group_name"))), "好友"));
            item.put("avatarUrl", "https://q1.qlogo.cn/g?b=qq&nk=" + id + "&s=100");
            addConversationSummary(item, conversation);
            result.add(item);
        }
        return result;
    }

    public List<Map<String, Object>> groups(long botId) throws Exception {
        requireBot(botId);
        List<Map<String, Object>> rows = actionRows(botId, "get_group_list", Map.of());
        Map<Long, BotConversation> conversations = conversationsByTarget(botId, "group");
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            long id = number(first(row.get("group_id"), row.get("id")), 0);
            if (id == 0) continue;
            LinkedHashMap<String, Object> item = new LinkedHashMap<>(row);
            item.put("id", id);
            item.put("groupId", id);
            item.put("name", firstNonBlank(text(row.get("group_name")), Long.toString(id)));
            item.put("avatarUrl", "https://p.qlogo.cn/gh/" + id + "/" + id + "/100/");
            addConversationSummary(item, conversations.get(id));
            result.add(item);
        }
        return result;
    }

    public List<Map<String, Object>> groupMembers(long botId, long groupId) throws Exception {
        requireBot(botId);
        List<Map<String, Object>> rows = actionRows(botId, "get_group_member_list", Map.of("group_id", groupId));
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            long id = number(first(row.get("user_id"), row.get("id")), 0);
            if (id == 0) continue;
            LinkedHashMap<String, Object> item = new LinkedHashMap<>(row);
            String card = text(row.get("card"));
            String nickname = text(row.get("nickname"));
            item.put("id", id);
            item.put("userId", id);
            item.put("name", firstNonBlank(card, nickname, Long.toString(id)));
            item.put("nickname", nickname);
            item.put("card", card);
            item.put("role", firstNonBlank(text(row.get("role")), "member"));
            item.put("avatarUrl", "https://q1.qlogo.cn/g?b=qq&nk=" + id + "&s=100");
            result.add(item);
        }
        return result;
    }

    public List<MessageView> messages(long botId, Long conversationId, String targetType, Long targetId,
                                      Long before, int limit) {
        requireBot(botId);
        BotConversation conversation;
        if (conversationId != null) {
            conversation = requireConversation(botId, conversationId);
        } else {
            if (targetId == null || targetId <= 0 || targetType == null || targetType.isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CONVERSATION",
                        "conversationId 或 targetType + targetId 至少提供一组");
            }
            conversation = conversationMapper.selectFirst(Where.where(BotConversation::getBotId).eq(botId)
                    .and(BotConversation::getConversationType).eq(normalizeType(targetType))
                    .and(BotConversation::getTargetId).eq(targetId));
            if (conversation == null) return List.of();
        }
        int boundedLimit = bounded(limit, 1, 200, 50);
        Where where = Where.where(BotMessage::getBotId).eq(botId)
                .and(BotMessage::getConversationId).eq(conversation.getId())
                .ifAnd(BotMessage::getId).lt(before)
                .orderBy(BotMessage::getId).desc()
                .limit(boundedLimit);
        List<BotMessage> rows = new ArrayList<>(messageMapper.select(where));
        Collections.reverse(rows);
        return rows.stream().map(this::messageView).toList();
    }

    @Transactional
    public void markRead(long botId, Long conversationId, String targetType, Long targetId) {
        requireBot(botId);
        if (conversationId == null && targetId != null && targetType != null && !targetType.isBlank()) {
            BotConversation conversation = conversationMapper.selectFirst(Where.where(BotConversation::getBotId).eq(botId)
                    .and(BotConversation::getConversationType).eq(normalizeType(targetType))
                    .and(BotConversation::getTargetId).eq(targetId));
            if (conversation == null) return;
            conversationId = conversation.getId();
        }
        if (conversationId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CONVERSATION", "缺少会话标识");
        }
        requireConversation(botId, conversationId);
        conversationMapper.markRead(conversationId, botId, System.currentTimeMillis());
        liveEventBus.emit(botId, "conversation.read", Map.of("conversationId", conversationId));
    }

    public MessageView send(long botId, SendMessageRequest request) throws Exception {
        requireBot(botId);
        ResolvedDestination destination = destination(botId, request);
        List<SegmentInput> inputs = segmentInputs(request);
        if (inputs.isEmpty() || inputs.size() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MESSAGE", "消息必须包含 1 到 100 个消息段");
        }
        List<MessageSegment> sdkSegments = new ArrayList<>();
        List<Map<String, Object>> persistedSegments = new ArrayList<>();
        for (SegmentInput input : inputs) {
            if (input == null || input.type() == null || !SEGMENT_TYPE.matcher(input.type()).matches()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SEGMENT", "消息段 type 无效");
            }
            Map<String, Object> rawData = input.data() == null ? Map.of() : input.data();
            Map<String, String> sdkData = new LinkedHashMap<>();
            rawData.forEach((key, value) -> sdkData.put(key, protocolString(value)));
            sdkSegments.add(MessageSegment.of(input.type(), sdkData));
            persistedSegments.add(Map.of("type", input.type(), "data", new LinkedHashMap<>(rawData)));
        }
        OneBotClient client = runtimeManager.requireClient(botId);
        MessageReceipt receipt = ("group".equals(destination.type())
                ? client.sendGroupMessage(destination.targetId(), sdkSegments)
                : client.sendPrivateMessage(destination.targetId(), sdkSegments)).get(25, TimeUnit.SECONDS);
        BotConfig bot = requireBot(botId);
        BotMessage message = persistence.persistOutgoing(botId, destination.type(), destination.targetId(),
                bot.getSelfId() == null ? 0 : bot.getSelfId(), receipt.messageId(), persistedSegments);
        MessageView view = messageView(message);
        liveEventBus.emit(botId, "message.sent", view);
        return view;
    }

    public Object action(long botId, String action, Map<String, Object> params) throws Exception {
        requireBot(botId);
        if (action == null || !ACTION_NAME.matcher(action).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ACTION", "OneBot action 名称无效");
        }
        JsonNode data = runtimeManager.requireClient(botId).call(action, params == null ? Map.of() : params)
                .get(25, TimeUnit.SECONDS);
        return json.convertValue(data, Object.class);
    }

    private List<Map<String, Object>> actionRows(long botId, String action, Map<String, Object> params)
            throws InterruptedException, ExecutionException, TimeoutException {
        JsonNode data = runtimeManager.requireClient(botId).call(action, params).get(25, TimeUnit.SECONDS);
        if (data == null || data.isNull()) return List.of();
        if (!data.isArray()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "INVALID_ONEBOT_RESPONSE",
                    "OneBot action " + action + " 未返回数组");
        }
        return json.convertValue(data, new TypeReference<>() { });
    }

    private Map<Long, BotConversation> conversationsByTarget(long botId, String type) {
        List<BotConversation> rows = conversationMapper.select(Where.where(BotConversation::getBotId).eq(botId)
                .and(BotConversation::getConversationType).eq(type));
        Map<Long, BotConversation> result = new HashMap<>();
        for (BotConversation conversation : rows) result.put(conversation.getTargetId(), conversation);
        return result;
    }

    private void addConversationSummary(Map<String, Object> item, BotConversation conversation) {
        item.put("conversationId", conversation == null ? null : conversation.getId());
        item.put("lastMessageSummary", conversation == null ? null : conversation.getLastMessageSummary());
        item.put("lastMessageAt", conversation == null ? null : conversation.getLastMessageAt());
        item.put("unreadCount", conversation == null || conversation.getUnreadCount() == null
                ? 0 : conversation.getUnreadCount());
    }

    private ResolvedDestination destination(long botId, SendMessageRequest request) {
        if (request == null) throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "请求内容不能为空");
        if (request.conversationId() != null) {
            BotConversation conversation = requireConversation(botId, request.conversationId());
            return new ResolvedDestination(conversation.getConversationType(), conversation.getTargetId());
        }
        String type = normalizeType(firstNonBlank(request.conversationType(), request.messageType(),
                request.targetType(), request.detailType()));
        Long target = request.targetId();
        if (target == null) target = "group".equals(type) ? request.groupId() : request.userId();
        if (target == null || target <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TARGET", "发送消息需要有效的会话或目标 ID");
        }
        return new ResolvedDestination(type, target);
    }

    private List<SegmentInput> segmentInputs(SendMessageRequest request) {
        if (request.segments() != null && !request.segments().isEmpty()) return request.segments();
        if (request.text() != null && !request.text().isEmpty()) {
            return List.of(new SegmentInput("text", Map.of("text", request.text())));
        }
        if (request.content() != null && !request.content().isEmpty()) {
            return List.of(new SegmentInput("text", Map.of("text", request.content())));
        }
        Object message = request.message();
        if (message instanceof String value && !value.isEmpty()) {
            return List.of(new SegmentInput("text", Map.of("text", value)));
        }
        if (message instanceof List<?> list) {
            List<SegmentInput> result = new ArrayList<>();
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> map)) continue;
                String type = text(map.get("type"));
                Map<String, Object> data = new LinkedHashMap<>();
                Object rawData = map.get("data");
                if (rawData instanceof Map<?, ?> values) {
                    values.forEach((key, value) -> data.put(String.valueOf(key), value));
                }
                result.add(new SegmentInput(type, data));
            }
            return result;
        }
        return List.of();
    }

    private BotConfig requireBot(long botId) {
        BotConfig bot = botMapper.selectById(botId);
        if (bot == null) throw ApiException.notFound("Bot");
        return bot;
    }

    private BotConversation requireConversation(long botId, long conversationId) {
        BotConversation conversation = conversationMapper.selectById(conversationId);
        if (conversation == null || conversation.getBotId() == null || conversation.getBotId() != botId) {
            throw ApiException.notFound("会话");
        }
        return conversation;
    }

    private ConversationView conversationView(BotConversation value) {
        return new ConversationView(value.getId(), value.getBotId(), value.getConversationType(), value.getTargetId(),
                value.getTitle(), value.getAvatarUrl(), value.getLastMessageSummary(), value.getLastMessageAt(),
                value.getUnreadCount() == null ? 0 : value.getUnreadCount(), value.getCreatedAt(), value.getUpdatedAt());
    }

    private MessageView messageView(BotMessage value) {
        Object segments = readJson(value.getSegmentsJson());
        return new MessageView(value.getId(), value.getBotId(), value.getConversationId(), value.getProtocolMessageId(),
                value.getDirection(), value.getConversationType(), value.getTargetId(), value.getSenderId(),
                value.getSenderName(), value.getRawMessage(), segments, segments,
                readJson(value.getRawEventJson()), Boolean.TRUE.equals(value.getRecalled()), value.getSentAt(),
                value.getCreatedAt());
    }

    private Object readJson(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return json.readValue(value, Object.class);
        } catch (JsonProcessingException ignored) {
            return value;
        }
    }

    private String protocolString(Object value) {
        if (value == null) return "";
        if (value instanceof String string) return string;
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SEGMENT", "消息段 data 无法序列化");
        }
    }

    private String normalizeType(String value) {
        if (value == null) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CONVERSATION_TYPE", "会话类型不能为空");
        return switch (value.trim().toLowerCase()) {
            case "private", "p2p", "friend", "user" -> "private";
            case "group" -> "group";
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CONVERSATION_TYPE",
                    "会话类型必须是 private 或 group");
        };
    }

    private int bounded(int value, int min, int max, int defaultValue) {
        int normalized = value <= 0 ? defaultValue : value;
        if (normalized < min || normalized > max) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGE_SIZE", "limit 必须在 " + min + " 到 " + max + " 之间");
        }
        return normalized;
    }

    private Object first(Object first, Object second) {
        return first != null ? first : second;
    }

    private long number(Object value, long fallback) {
        if (value instanceof Number number) return number.longValue();
        try {
            return value == null ? fallback : Long.parseLong(value.toString());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private String text(Object value) {
        return value == null ? "" : value.toString();
    }

    private String firstNonBlank(String... values) {
        for (String value : values) if (value != null && !value.isBlank()) return value;
        return "";
    }

    private record ResolvedDestination(String type, long targetId) {
    }

    public record ConversationView(long id, long botId, String conversationType, long targetId, String title,
                                   String avatarUrl, String lastMessageSummary, Long lastMessageAt, int unreadCount,
                                   Long createdAt, Long updatedAt) {
    }

    public record SegmentInput(String type, Map<String, Object> data) {
    }

    public record SendMessageRequest(Long conversationId, String conversationType, String messageType,
                                     String targetType, String detailType, Long targetId,
                                     Long userId, Long groupId, String text, String content,
                                     List<SegmentInput> segments, Object message) {
    }

    public record MessageView(long id, long botId, long conversationId, Long messageId, String direction,
                              String conversationType, Long targetId, Long senderId, String senderName,
                              String rawMessage, Object message, Object segments, Object rawEvent, boolean recalled,
                              Long sentAt, Long createdAt) {
    }
}
