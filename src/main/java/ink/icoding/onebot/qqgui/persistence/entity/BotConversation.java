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
@TableName(value = "bot_conversation", description = "OneBot private and group conversations")
public class BotConversation extends PO {
    @ID(generateType = PrimaryGenerateType.AUTO)
    private Long id;

    private Long botId;

    @TableField(length = 16)
    private String conversationType;

    private Long targetId;

    @TableField(length = 240)
    private String title;

    @TableField(length = 2048)
    private String avatarUrl;

    @TableField(length = 4096)
    private String lastMessageSummary;

    private Long lastMessageAt;
    private Integer unreadCount;
    private Long createdAt;
    private Long updatedAt;
}
