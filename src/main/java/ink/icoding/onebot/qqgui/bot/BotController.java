package ink.icoding.onebot.qqgui.bot;

import ink.icoding.onebot.qqgui.api.ApiException;
import ink.icoding.onebot.qqgui.realtime.LiveEventBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/bots")
public class BotController {
    private final BotManagementService bots;
    private final LiveEventBus liveEventBus;

    public BotController(BotManagementService bots, LiveEventBus liveEventBus) {
        this.bots = bots;
        this.liveEventBus = liveEventBus;
    }

    @GetMapping
    public List<BotManagementService.BotView> list() {
        return bots.list();
    }

    @GetMapping("/{id}")
    public BotManagementService.BotView get(@PathVariable long id) {
        return bots.get(id);
    }

    @PostMapping
    public ResponseEntity<BotManagementService.BotView> create(
            @RequestBody BotManagementService.BotUpsertRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bots.create(request));
    }

    @PutMapping("/{id}")
    public BotManagementService.BotView update(@PathVariable long id,
                                               @RequestBody BotManagementService.BotUpsertRequest request) {
        return bots.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id, @RequestBody Object request) {
        bots.delete(id, confirmation(request));
        return ResponseEntity.noContent().build();
    }

    @PostMapping({"/test-connection", "/test"})
    public BotManagementService.ConnectionTestResult testConnection(@RequestBody ConnectionTestRequest request)
            throws Exception {
        return bots.test(firstDefined(request.wsUrl(), request.wsAddress()),
                firstDefined(request.token(), request.accessToken()));
    }

    @PostMapping({"/{id}/test-connection", "/{id}/test"})
    public BotManagementService.ConnectionTestResult testExisting(@PathVariable long id) throws Exception {
        BotManagementService.BotView bot = bots.get(id);
        return bots.test(bot.wsUrl(), bot.token());
    }

    @PostMapping("/{id}/connect")
    public BotManagementService.BotView connect(@PathVariable long id) throws Exception {
        return bots.connect(id);
    }

    @PostMapping("/{id}/disconnect")
    public BotManagementService.BotView disconnect(@PathVariable long id) {
        return bots.disconnect(id);
    }

    @PostMapping("/{id}/reconnect")
    public BotManagementService.BotView reconnect(@PathVariable long id) throws Exception {
        return bots.reconnect(id);
    }

    @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable long id) {
        bots.get(id);
        return liveEventBus.subscribe(id);
    }

    @SuppressWarnings("unchecked")
    private String confirmation(Object request) {
        if (request instanceof String value) return value;
        if (request instanceof Map<?, ?> map) {
            Object value = map.get("confirmation");
            return value == null ? null : value.toString();
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, "DELETE_CONFIRMATION_REQUIRED", "请输入“删除”以确认操作");
    }

    private String firstDefined(String first, String second) {
        return first != null ? first : second;
    }

    public record ConnectionTestRequest(String wsUrl, String wsAddress, String token, String accessToken) {
    }
}
