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
@TableName(value = "bot_event_log", description = "Raw OneBot events")
public class BotEventLog extends PO {
    @ID(generateType = PrimaryGenerateType.AUTO)
    private Long id;

    private Long botId;

    @TableField(length = 64)
    private String postType;

    @TableField(length = 64)
    private String detailType;

    @TableField(length = 65535)
    private String rawJson;

    private Long occurredAt;
    private Long createdAt;
}
