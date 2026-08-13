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
@TableName(value = "bot_message", description = "Persisted OneBot messages")
public class BotMessage extends PO {
    @ID(generateType = PrimaryGenerateType.AUTO)
    private Long id;

    private Long botId;
    private Long conversationId;
    private Long protocolMessageId;

    @TableField(length = 16)
    private String direction;

    @TableField(length = 16)
    private String conversationType;

    private Long targetId;
    private Long senderId;

    @TableField(length = 240)
    private String senderName;

    @TableField(length = 16383)
    private String rawMessage;

    @TableField(length = 65535)
    private String segmentsJson;

    @TableField(length = 65535)
    private String rawEventJson;

    private Boolean recalled;
    private Long sentAt;
    private Long createdAt;
}
