package ink.icoding.onebot.qqgui.script;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api")
public final class BotScriptController {

    private final BotScriptService scripts;
    private final ScriptResources resources;

    public BotScriptController(BotScriptService scripts, ScriptResources resources) {
        this.scripts = scripts;
        this.resources = resources;
    }

    @GetMapping("/bots/{botId}/script")
    public BotScriptView get(@PathVariable long botId) {
        return scripts.get(botId);
    }

    @PutMapping("/bots/{botId}/script")
    public ScriptUpdateResponse update(
            @PathVariable long botId,
            @Valid @RequestBody ScriptUpdateRequest request
    ) {
        return scripts.update(botId, request);
    }

    @PostMapping("/bots/{botId}/script/reload")
    public ScriptUpdateResponse reload(@PathVariable long botId) {
        return scripts.reload(botId);
    }

    @GetMapping("/bots/{botId}/script/logs")
    public ScriptLogPage logs(
            @PathVariable long botId,
            @RequestParam(defaultValue = "0") long after,
            @RequestParam(defaultValue = "500") int limit
    ) {
        return scripts.logs(botId, after, limit);
    }

    @DeleteMapping("/bots/{botId}/script/logs")
    public void clearLogs(@PathVariable long botId) {
        scripts.clearLogs(botId);
    }

    @GetMapping(value = "/script/definition", produces = "text/plain;charset=UTF-8")
    public ResponseEntity<String> definition(@RequestHeader(value = "Accept-Language", required = false) String language) {
        String selectedLanguage = resources.preferredLanguage(language);
        return ResponseEntity.ok()
                .header(HttpHeaders.VARY, HttpHeaders.ACCEPT_LANGUAGE)
                .header(HttpHeaders.CONTENT_LANGUAGE, selectedLanguage)
                .body(resources.definition(selectedLanguage));
    }

    @GetMapping(value = "/script/help", produces = "text/markdown;charset=UTF-8")
    public String help() {
        return resources.help();
    }
}
