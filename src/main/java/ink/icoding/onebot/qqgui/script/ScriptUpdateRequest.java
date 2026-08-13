package ink.icoding.onebot.qqgui.script;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ScriptUpdateRequest(
        @NotNull @Size(max = 1_048_576) String code,
        Boolean enabled,
        Boolean activate
) {
}
