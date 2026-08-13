package ink.icoding.onebot.qqgui.script;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

@Component
public final class ScriptResources {

    private final String bootstrap = read("script/bootstrap.js");
    private final String defaultScript = read("script/default-script.js");
    private static final Pattern API_METHOD = Pattern.compile("^  ([A-Za-z][A-Za-z0-9]*)\\(.*");
    private static final Map<String, LocalizedDoc> DEFINITION_DOCS = Map.ofEntries(
            doc("bot", "The current bot's complete OneBot action API.", "当前 Bot 的完整 OneBot 操作 API。"),
            doc("botId", "The database identifier of the current bot.", "当前 Bot 的数据库 ID。"),
            doc("eventTime", "Unix timestamp in seconds when the event occurred.", "事件发生时的 Unix 秒级时间戳。"),
            doc("selfId", "QQ ID of the bot that received this event.", "收到此事件的 Bot QQ 号。"),
            doc("postType", "Top-level OneBot event category.", "OneBot 顶层事件类型。"),
            doc("messageType", "Whether this is a private or group message.", "消息来自私聊还是群聊。"),
            doc("messageId", "Message identifier assigned by the OneBot implementation.", "OneBot 实现端分配的消息 ID。"),
            doc("userId", "QQ ID of the user associated with the event.", "与事件相关的用户 QQ 号。"),
            doc("groupId", "QQ group ID; available for group messages and group events.", "群号；在群消息和群事件中可用。"),
            doc("rawMessage", "Plain-text representation of the received message.", "收到消息的纯文本表示。"),
            doc("message", "Original message content as text or OneBot message segments.", "原始消息内容，为文本或 OneBot 消息段数组。"),
            doc("sender", "Sender information supplied by the OneBot implementation.", "OneBot 实现端提供的发送者信息。"),
            doc("call", "Call any OneBot or implementation-specific action.", "调用任意 OneBot 或实现端扩展动作。"),
            doc("emit", "Publish a custom payload through the management UI live-event channel.", "通过管理端实时事件通道发布自定义数据。"),
            doc("sendPrivateMessage", "Send a private message and return its receipt.", "发送私聊消息并返回消息回执。"),
            doc("sendGroupMessage", "Send a group message and return its receipt.", "发送群消息并返回消息回执。"),
            doc("sendMessage", "Send a private or group message according to the message type.", "根据消息类型发送私聊或群消息。"),
            doc("deleteMessage", "Recall a message by its message ID.", "根据消息 ID 撤回消息。"),
            doc("getMessage", "Get the complete details of a message.", "获取一条消息的完整详情。"),
            doc("sendLike", "Send likes to a user.", "给指定用户点赞。"),
            doc("kickGroupMember", "Remove a member from a group.", "将成员移出群聊。"),
            doc("banGroupMember", "Mute a group member for a duration in seconds.", "禁言群成员，时长单位为秒。"),
            doc("approveFriendRequest", "Approve or reject a friend request.", "同意或拒绝好友请求。"),
            doc("approveGroupRequest", "Approve or reject a group join request or invitation.", "同意或拒绝加群申请或群邀请。"),
            doc("on", "Listen for an event by its OneBot event-map key.", "根据 OneBot 事件映射名称监听事件。"),
            doc("onMessage", "Listen for all private and group messages.", "监听所有私聊和群聊消息。"),
            doc("onPrivateMessage", "Listen for private messages.", "监听私聊消息。"),
            doc("onGroupMessage", "Listen for group messages.", "监听群聊消息。"),
            doc("onNotice", "Listen for OneBot notice events.", "监听 OneBot 通知事件。"),
            doc("onRequest", "Listen for all friend and group requests.", "监听所有好友和群请求事件。"),
            doc("onFriendRequest", "Listen for friend requests.", "监听好友请求事件。"),
            doc("onGroupRequest", "Listen for group join and invitation requests.", "监听加群申请和群邀请事件。"),
            doc("onMetaEvent", "Listen for lifecycle and heartbeat meta events.", "监听生命周期和心跳元事件。"),
            doc("onLifecycle", "Listen for lifecycle events.", "监听生命周期事件。"),
            doc("onHeartbeat", "Listen for heartbeat events.", "监听心跳事件。"),
            doc("onEvent", "Listen for every OneBot event received by the current bot.", "监听当前 Bot 收到的全部 OneBot 事件。"),
            doc("onError", "Handle errors thrown or rejected by script event handlers.", "处理脚本事件处理器抛出或异步拒绝的异常。")
    );

    private final String definitionTemplate = read("script/script-api.d.ts");
    private final String help = read("script/script-help.md");

    public String bootstrap() {
        return bootstrap;
    }

    public String defaultScript() {
        return defaultScript;
    }

    public String definition() {
        return definition("en");
    }

    public String definition(String acceptLanguage) {
        boolean chinese = preferredLanguage(acceptLanguage).equals("zh-CN");
        String localized = definitionTemplate;
        for (var entry : DEFINITION_DOCS.entrySet()) {
            LocalizedDoc text = entry.getValue();
            localized = localized.replace("{{doc." + entry.getKey() + "}}", chinese ? text.zh() : text.en());
        }
        return documentOneBotMethods(localized, chinese);
    }

    public String preferredLanguage(String acceptLanguage) {
        if (acceptLanguage == null || acceptLanguage.isBlank()) {
            return "en";
        }
        String primary = acceptLanguage.split(",", 2)[0].trim().toLowerCase(Locale.ROOT);
        return primary.equals("zh") || primary.startsWith("zh-") || primary.startsWith("zh_") ? "zh-CN" : "en";
    }

    public String help() {
        return help;
    }

    private static String read(String path) {
        try (var input = new ClassPathResource(path).getInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Missing required classpath resource " + path, exception);
        }
    }

    private static String documentOneBotMethods(String definition, boolean chinese) {
        StringBuilder result = new StringBuilder(definition.length() + 4096);
        boolean insideApi = false;
        String previous = "";
        for (String line : definition.split("\\R", -1)) {
            String trimmed = line.trim();
            if (trimmed.equals("interface OneBotApi {")) {
                insideApi = true;
            } else if (insideApi && trimmed.equals("}")) {
                insideApi = false;
            }
            var matcher = API_METHOD.matcher(line);
            if (insideApi && matcher.matches() && !previous.trim().endsWith("*/")) {
                String method = matcher.group(1);
                result.append("  /** ")
                        .append(chinese ? "调用 OneBot 动作 `" : "Call the OneBot action `")
                        .append(method)
                        .append(chinese ? "`。" : "`.")
                        .append(" */\n");
            }
            result.append(line).append('\n');
            previous = line;
        }
        return result.toString();
    }

    private static Map.Entry<String, LocalizedDoc> doc(String key, String en, String zh) {
        return Map.entry(key, new LocalizedDoc(en, zh));
    }

    private record LocalizedDoc(String en, String zh) {
    }
}
