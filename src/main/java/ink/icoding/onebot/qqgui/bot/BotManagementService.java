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
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Service
public class BotManagementService {
    private static final Set<String> LLM_TYPES = Set.of("OpenAI", "OpenAIResponse", "Anthropic");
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
        applyLlm(bot, values.llm());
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
        applyLlm(bot, values.llm());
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
        LlmValues llm = validatedLlm(request.llm(), existing);
        return new Values(name.trim(), wsUrl.trim(), emptyToNull(token), autoConnect, llm);
    }

    private LlmValues validatedLlm(LlmConfigRequest request, BotConfig existing) {
        if (request == null) {
            return existing == null ? new LlmValues(null, null, null, null, null)
                    : new LlmValues(existing.getLlmType(), existing.getLlmBaseUrl(), existing.getLlmModel(),
                    existing.getLlmApiKey(), existing.getLlmThinkingEnabled());
        }
        String type = emptyToNull(request.type());
        String baseUrl = emptyToNull(request.baseUrl());
        String model = emptyToNull(request.model());
        String apiKey = request.apiKey() == null && existing != null
                ? existing.getLlmApiKey() : emptyToNull(request.apiKey());
        boolean anyConfigured = type != null || baseUrl != null || model != null || apiKey != null;
        if (!anyConfigured) return new LlmValues(null, null, null, null, request.thinkingEnabled());
        if (type == null || !LLM_TYPES.contains(type)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LLM_TYPE", "LLM 类型必须是 OpenAI、OpenAIResponse 或 Anthropic");
        }
        validateHttpUrl(baseUrl, "LLM Base URL");
        if (model == null || model.length() > 255) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LLM_MODEL", "LLM 模型名称不能为空且不能超过 255 个字符");
        }
        if (apiKey != null && apiKey.length() > 8192) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LLM_API_KEY", "LLM API Key 过长");
        }
        return new LlmValues(type, baseUrl.trim(), model.trim(), apiKey, request.thinkingEnabled());
    }

    private void validateHttpUrl(String value, String label) {
        if (value == null || value.length() > 2048) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LLM_BASE_URL", label + " 不能为空且不能超过 2048 个字符");
        }
        try {
            URI uri = URI.create(value.trim());
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null) throw new IllegalArgumentException();
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LLM_BASE_URL", label + " 必须是有效的 http:// 或 https:// 地址");
        }
    }

    private void applyLlm(BotConfig bot, LlmValues llm) {
        bot.setLlmType(llm.type());
        bot.setLlmBaseUrl(llm.baseUrl());
        bot.setLlmModel(llm.model());
        bot.setLlmApiKey(llm.apiKey());
        bot.setLlmThinkingEnabled(llm.thinkingEnabled());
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
                Boolean.TRUE.equals(bot.getAutoConnect()),
                new LlmConfigView(bot.getLlmType(), bot.getLlmBaseUrl(), bot.getLlmModel(),
                        bot.getLlmApiKey(), bot.getLlmThinkingEnabled()),
                bot.getSelfId(), bot.getNickname(), bot.getAvatarUrl(),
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

    private record Values(String name, String wsUrl, String token, boolean autoConnect, LlmValues llm) {
    }

    private record LlmValues(String type, String baseUrl, String model, String apiKey, Boolean thinkingEnabled) {
    }

    public record BotUpsertRequest(String name, String wsUrl, String wsAddress, String token,
                                   String accessToken, Boolean autoConnect, LlmConfigRequest llm) {
    }

    public record LlmConfigRequest(String type, String baseUrl, String model, String apiKey,
                                   Boolean thinkingEnabled) {
    }

    public record LlmConfigView(String type, String baseUrl, String model, String apiKey,
                                Boolean thinkingEnabled) {
        public boolean configured() {
            return type != null && baseUrl != null && model != null;
        }
    }

    public record BotView(long id, String name, String wsUrl, String token, boolean autoConnect, LlmConfigView llm,
                          Long selfId, String nickname, String avatarUrl, String status, boolean online,
                          String lastError, Long lastMessageAt, Long lastConnectedAt, Long createdAt, Long updatedAt) {
    }

    public record ConnectionTestResult(boolean success, long selfId, String nickname, long latencyMs) {
    }
}
