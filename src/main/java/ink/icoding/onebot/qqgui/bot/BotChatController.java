package ink.icoding.onebot.qqgui.bot;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/bots/{botId}")
public class BotChatController {
    private final BotChatService chat;

    public BotChatController(BotChatService chat) {
        this.chat = chat;
    }

    @GetMapping("/conversations")
    public List<BotChatService.ConversationView> conversations(@PathVariable long botId,
                                                               @RequestParam(required = false) String type,
                                                               @RequestParam(defaultValue = "200") int limit) {
        return chat.conversations(botId, type, limit);
    }

    @GetMapping("/friends")
    public List<Map<String, Object>> friends(@PathVariable long botId) throws Exception {
        return chat.friends(botId);
    }

    @GetMapping("/groups")
    public List<Map<String, Object>> groups(@PathVariable long botId) throws Exception {
        return chat.groups(botId);
    }

    @GetMapping("/groups/{groupId}/members")
    public List<Map<String, Object>> groupMembers(@PathVariable long botId, @PathVariable long groupId)
            throws Exception {
        return chat.groupMembers(botId, groupId);
    }

    @GetMapping("/messages")
    public List<BotChatService.MessageView> messages(@PathVariable long botId,
                                                     @RequestParam(required = false) Long conversationId,
                                                     @RequestParam(required = false) String targetType,
                                                     @RequestParam(required = false) Long targetId,
                                                     @RequestParam(required = false) Long before,
                                                     @RequestParam(required = false) Integer size,
                                                     @RequestParam(defaultValue = "50") int limit) {
        return chat.messages(botId, conversationId, targetType, targetId, before, size == null ? limit : size);
    }

    @PostMapping("/mark-read")
    public Map<String, Object> markRead(@PathVariable long botId, @RequestBody MarkReadRequest request) {
        chat.markRead(botId, request.conversationId(), request.targetType(), request.targetId());
        LinkedHashMap<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("conversationId", request.conversationId());
        result.put("targetId", request.targetId());
        return result;
    }

    @PostMapping("/send")
    public BotChatService.MessageView send(@PathVariable long botId,
                                           @RequestBody BotChatService.SendMessageRequest request) throws Exception {
        return chat.send(botId, request);
    }

    @PostMapping("/actions/{action}")
    public Object action(@PathVariable long botId, @PathVariable String action,
                         @RequestBody(required = false) Map<String, Object> params) throws Exception {
        return chat.action(botId, action, params);
    }

    @PostMapping("/messages/send")
    public BotChatService.MessageView sendCompatibility(@PathVariable long botId,
                                                        @RequestBody BotChatService.SendMessageRequest request)
            throws Exception {
        return chat.send(botId, request);
    }

    @PostMapping("/messages/mark-read")
    public Map<String, Object> markReadCompatibility(@PathVariable long botId,
                                                     @RequestBody MarkReadRequest request) {
        return markRead(botId, request);
    }

    @PostMapping("/actions")
    public Object actionCompatibility(@PathVariable long botId, @RequestBody ActionRequest request) throws Exception {
        return chat.action(botId, request.action(), request.params());
    }

    @PostMapping("/messages/upload")
    public Map<String, Object> upload(@PathVariable long botId, @RequestParam MultipartFile file,
                                      @RequestParam(defaultValue = "file") String type) throws Exception {
        if (file.isEmpty()) throw new IllegalArgumentException("上传文件不能为空");
        if (file.getSize() > 20L * 1024 * 1024) throw new IllegalArgumentException("上传文件不能超过 20 MiB");
        String normalized = "image".equals(type) ? "image" : "file";
        String reference = "base64://" + Base64.getEncoder().encodeToString(file.getBytes());
        Map<String, Object> segment = Map.of("type", normalized,
                "data", Map.of("file", reference, "name", file.getOriginalFilename() == null ? "file" : file.getOriginalFilename()));
        return Map.of("segment", segment, "name", file.getOriginalFilename() == null ? "file" : file.getOriginalFilename());
    }

    public record MarkReadRequest(Long conversationId, String targetType, Long targetId) {
    }

    public record ActionRequest(String action, Map<String, Object> params) {
    }
}
