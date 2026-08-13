package ink.icoding.onebot.qqgui.script;

import ink.icoding.onebot.qqgui.auth.SessionService;
import ink.icoding.onebot.qqgui.bot.BotManagementService;
import ink.icoding.onebot.qqgui.persistence.entity.AppUser;
import ink.icoding.onebot.qqgui.persistence.mapper.AppUserMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:bot-script-init-test;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.mybatis.smart.auto-sync-db=true"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BotScriptInitializationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BotManagementService bots;

    @Autowired
    private BotScriptMapper scripts;

    @Autowired
    private ScriptRuntimeManager runtimes;

    @Autowired
    private AppUserMapper users;

    @Autowired
    private SessionService sessions;

    private Long botId;

    @AfterEach
    void cleanUp() {
        if (botId != null) {
            bots.delete(botId, "删除");
            botId = null;
        }
    }

    @Test
    void getScriptCreatesInputPrimaryKeyRowAndStartsContext() throws Exception {
        BotManagementService.BotView bot = bots.create(new BotManagementService.BotUpsertRequest(
                "script-integration-bot",
                "ws://127.0.0.1:65534",
                null,
                null,
                null,
                false,
                null
        ));
        botId = bot.id();
        assertNull(scripts.selectById(botId), "Bot creation should not pre-create a script row");

        Cookie sessionCookie = authenticatedCookie();
        mockMvc.perform(get("/api/bots/{botId}/script", botId).cookie(sessionCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.botId").value(botId))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.running").value(true))
                .andExpect(jsonPath("$.activeVersion").value(1))
                .andExpect(jsonPath("$.draftIsActive").value(true));

        BotScriptRecord persisted = scripts.selectById(botId);
        assertNotNull(persisted);
        assertEquals(botId, persisted.getBotId());
        assertEquals(1L, persisted.getActiveVersion());
        assertTrue(Boolean.TRUE.equals(persisted.getEnabled()));
        assertTrue(persisted.getActiveCode().contains("onMessage"));
        assertTrue(runtimes.isRunning(botId), "GET must start the per-bot GraalJS Context");
    }

    private Cookie authenticatedCookie() {
        long now = System.currentTimeMillis();
        AppUser user = new AppUser();
        user.setUsername("script-integration-user-" + now);
        user.setPasswordHash("not-used-by-session-test");
        user.setMustChangePassword(false);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        users.insert(user);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        sessions.create(user, request, response);
        Cookie cookie = response.getCookie(SessionService.COOKIE_NAME);
        assertNotNull(cookie);
        return cookie;
    }
}
