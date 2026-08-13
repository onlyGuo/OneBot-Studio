package ink.icoding.onebot.qqgui.persistence.entity;

import ink.icoding.smartmybatis.entity.po.PO;
import ink.icoding.smartmybatis.entity.po.enums.ID;
import ink.icoding.smartmybatis.entity.po.enums.PrimaryGenerateType;
import ink.icoding.smartmybatis.entity.po.enums.TableField;
import ink.icoding.smartmybatis.entity.po.enums.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@TableName(value = "bot_config", description = "Managed OneBot connections")
public class BotConfig extends PO {
    @ID(generateType = PrimaryGenerateType.AUTO)
    private Long id;

    @TableField(length = 160)
    private String name;

    @TableField(length = 2048)
    private String wsUrl;

    @TableField(length = 8192)
    private String accessToken;

    private Boolean autoConnect;

    @TableField(length = 32)
    private String llmType;

    @TableField(length = 2048)
    private String llmBaseUrl;

    @TableField(length = 255)
    private String llmModel;

    @TableField(length = 8192)
    private String llmApiKey;

    private Boolean llmThinkingEnabled;
    private Long selfId;

    @TableField(length = 160)
    private String nickname;

    @TableField(length = 2048)
    private String avatarUrl;

    private Long lastConnectedAt;
    private Long lastMessageAt;
    private Long createdAt;
    private Long updatedAt;

    @Override
    public String toString() {
        return "BotConfig{id=" + id + ", name='" + name + "', wsUrl='" + wsUrl
                + "', autoConnect=" + autoConnect + "}";
    }
}
