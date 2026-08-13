package ink.icoding.onebot.qqgui.script;

import ink.icoding.smartmybatis.entity.po.PO;
import ink.icoding.smartmybatis.entity.po.enums.ID;
import ink.icoding.smartmybatis.entity.po.enums.PrimaryGenerateType;
import ink.icoding.smartmybatis.entity.po.enums.TableField;
import ink.icoding.smartmybatis.entity.po.enums.TableName;

/**
 * One persistent script slot per bot. Draft and active source are deliberately
 * separate so a syntax/runtime error can never overwrite the last known-good
 * script.
 */
@TableName(value = "bot_script", description = "OneBot GraalJS scripts")
public class BotScriptRecord extends PO {

    @ID(generateType = PrimaryGenerateType.INPUT)
    private Long botId;

    @TableField(length = 1_048_576, description = "Latest editor draft")
    private String draftCode;

    @TableField(length = 1_048_576, description = "Last successfully activated source")
    private String activeCode;

    private Boolean enabled;
    private Long activeVersion;

    @TableField(length = 16_383, description = "Last validation or activation error")
    private String lastError;

    private Long updatedAt;
    private Long activatedAt;

    public Long getBotId() {
        return botId;
    }

    public void setBotId(Long botId) {
        this.botId = botId;
    }

    public String getDraftCode() {
        return draftCode;
    }

    public void setDraftCode(String draftCode) {
        this.draftCode = draftCode;
    }

    public String getActiveCode() {
        return activeCode;
    }

    public void setActiveCode(String activeCode) {
        this.activeCode = activeCode;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Long getActiveVersion() {
        return activeVersion;
    }

    public void setActiveVersion(Long activeVersion) {
        this.activeVersion = activeVersion;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public Long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Long getActivatedAt() {
        return activatedAt;
    }

    public void setActivatedAt(Long activatedAt) {
        this.activatedAt = activatedAt;
    }
}
