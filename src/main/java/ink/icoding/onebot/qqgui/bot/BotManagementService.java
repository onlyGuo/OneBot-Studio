package ink.icoding.onebot.qqgui.bot;

import ink.icoding.onebot4j.model.LoginInfo;
import ink.icoding.onebot.qqgui.api.ApiException;
import ink.icoding.onebot.qqgui.persistence.entity.BotConfig;
import ink.icoding.onebot.qqgui.persistence.entity.BotConversation;
import ink.icoding.onebot.qqgui.persistence.entity.BotEventLog;
import ink.icoding.onebot.qqgui.persistence.entity.BotMessage;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConfigMapper;
import ink.icoding.onebot.qqgui.persistence.mapper.BotConversationMapper;
import ink.icoding.onebot.qqgui.persistence.mapper.BotEventLogMapper;
import ink.icoding.onebot.qqgui.persistence.mapper.BotMessageMapper;
import ink.icoding.onebot.qqgui.script.BotScriptService;
import ink.icoding.smartmybatis.entity.expression.Where;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Service
public class BotManagementService {
    private final BotConfigMapper botMapper;
    private final BotConversationMapper conversationMapper;
    private final BotMessageMapper messageMapper;
    private final BotEventLogMapper eventMapper;
    private final BotRuntimeManager runtimeManager;
    private final BotScriptService scriptService;

    public BotManagementService(BotConfigMapper botMapper, BotConversationMapper conversationMapper,
                                BotMessageMapper messageMapper, BotEventLogMapper eventMapper,
                                BotRuntimeManager runtimeManager, BotScriptService scriptService) {
        this.botMapper = botMapper;
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.eventMapper = eventMapper;
        this.runtimeManager = runtimeManager;
        this.scriptService = scriptService;
    }

    public List<BotView> list() {
        return botMapper.select(Where.where().orderBy(BotConfig::getId).asc()).stream().map(this::view).toList();
    }

    public BotView get(long id) {
        return view(require(id));
    }

    @Transactional
    public BotView create(BotUpsertRequest request) {
        Values values = validated(request, null);
        long now = System.currentTimeMillis();
        BotConfig bot = new BotConfig();
        bot.setName(values.name());
        bot.setWsUrl(values.wsUrl());
        bot.setAccessToken(values.token());
        bot.setAutoConnect(values.autoConnect());
        bot.setCreatedAt(now);
        bot.setUpdatedAt(now);
        botMapper.insert(bot);
        if (values.autoConnect()) runtimeManager.configurationChanged(bot.getId(), true);
        return view(botMapper.selectById(bot.getId()));
    }

    @Transactional
    public BotView update(long id, BotUpsertRequest request) {
        BotConfig bot = require(id);
        Values values = validated(request, bot);
        boolean connectionChanged = !bot.getWsUrl().equals(values.wsUrl())
                || !nullToEmpty(bot.getAccessToken()).equals(nullToEmpty(values.token()));
        bot.setName(values.name());
        bot.setWsUrl(values.wsUrl());
        bot.setAccessToken(values.token());
        bot.setAutoConnect(values.autoConnect());
        bot.setUpdatedAt(System.currentTimeMillis());
        botMapper.updateById(bot);
        if (connectionChanged || runtimeManager.status(id).online() != values.autoConnect()) {
            runtimeManager.configurationChanged(id, values.autoConnect());
        }
        return view(botMapper.selectById(id));
    }

    @Transactional
    public void delete(long id, String confirmation) {
        require(id);
        if (!"删除".equals(confirmation)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DELETE_CONFIRMATION_REQUIRED", "请输入“删除”以确认操作");
        }
        runtimeManager.stopRuntime(id, "bot deleted");
        messageMapper.delete(Where.where(BotMessage::getBotId).eq(id));
        conversationMapper.delete(Where.where(BotConversation::getBotId).eq(id));
        eventMapper.delete(Where.where(BotEventLog::getBotId).eq(id));
        scriptService.deleteForBot(id);
        botMapper.deleteById(id);
    }

    public BotView connect(long id) throws ExecutionException, InterruptedException, TimeoutException {
        runtimeManager.connect(id).get(25, TimeUnit.SECONDS);
        return get(id);
    }

    public BotView reconnect(long id) throws ExecutionException, InterruptedException, TimeoutException {
        runtimeManager.reconnect(id).get(25, TimeUnit.SECONDS);
        return get(id);
    }

    public BotView disconnect(long id) {
        runtimeManager.disconnect(id);
        return get(id);
    }

    public ConnectionTestResult test(String wsUrl, String token)
            throws ExecutionException, InterruptedException, TimeoutException {
        validateWsUrl(wsUrl);
        long started = System.nanoTime();
        LoginInfo login = runtimeManager.testConnection(wsUrl.trim(), emptyToNull(token)).get(25, TimeUnit.SECONDS);
        return new ConnectionTestResult(true, login.userId(), login.nickname(),
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
    }

    private BotConfig require(long id) {
        BotConfig bot = botMapper.selectById(id);
        if (bot == null) throw ApiException.notFound("Bot");
        return bot;
    }

    private Values validated(BotUpsertRequest request, BotConfig existing) {
        if (request == null) throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "请求内容不能为空");
        String name = firstDefined(request.name(), existing == null ? null : existing.getName());
        String wsUrl = firstDefined(firstDefined(request.wsUrl(), request.wsAddress()),
                existing == null ? null : existing.getWsUrl());
        boolean tokenProvided = request.token() != null || request.accessToken() != null;
        String token = tokenProvided ? firstDefined(request.token(), request.accessToken())
                : existing == null ? null : existing.getAccessToken();
        boolean autoConnect = request.autoConnect() != null ? request.autoConnect()
                : existing == null || Boolean.TRUE.equals(existing.getAutoConnect());
        if (name == null || name.isBlank() || name.length() > 160) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BOT_NAME", "Bot 名称不能为空且不能超过 160 个字符");
        }
        validateWsUrl(wsUrl);
        if (token != null && token.length() > 8192) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TOKEN", "Token 过长");
        }
        return new Values(name.trim(), wsUrl.trim(), emptyToNull(token), autoConnect);
    }

    private void validateWsUrl(String wsUrl) {
        if (wsUrl == null || wsUrl.isBlank() || wsUrl.length() > 2048) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WS_URL", "WS 地址不能为空且不能超过 2048 个字符");
        }
        try {
            URI uri = URI.create(wsUrl.trim());
            if (!("ws".equalsIgnoreCase(uri.getScheme()) || "wss".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WS_URL", "WS 地址必须是有效的 ws:// 或 wss:// 地址");
        }
    }

    private BotView view(BotConfig bot) {
        BotRuntimeManager.RuntimeStatus runtime = runtimeManager.status(bot.getId());
        return new BotView(bot.getId(), bot.getName(), bot.getWsUrl(), bot.getAccessToken(),
                Boolean.TRUE.equals(bot.getAutoConnect()), bot.getSelfId(), bot.getNickname(), bot.getAvatarUrl(),
                runtime.state(), runtime.online(), runtime.lastError(), bot.getLastMessageAt(), bot.getLastConnectedAt(),
                bot.getCreatedAt(), bot.getUpdatedAt());
    }

    private String firstDefined(String first, String fallback) {
        return first != null ? first : fallback;
    }

    private String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record Values(String name, String wsUrl, String token, boolean autoConnect) {
    }

    public record BotUpsertRequest(String name, String wsUrl, String wsAddress, String token,
                                   String accessToken, Boolean autoConnect) {
    }

    public record BotView(long id, String name, String wsUrl, String token, boolean autoConnect,
                          Long selfId, String nickname, String avatarUrl, String status, boolean online,
                          String lastError, Long lastMessageAt, Long lastConnectedAt, Long createdAt, Long updatedAt) {
    }

    public record ConnectionTestResult(boolean success, long selfId, String nickname, long latencyMs) {
    }
}
