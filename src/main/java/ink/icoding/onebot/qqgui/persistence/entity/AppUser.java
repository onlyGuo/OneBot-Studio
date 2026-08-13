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
@TableName(value = "app_user", description = "OneBot GUI users")
public class AppUser extends PO {
    @ID(generateType = PrimaryGenerateType.AUTO)
    private Long id;

    @TableField(length = 100)
    private String username;

    @TableField(length = 100)
    private String passwordHash;

    private Boolean mustChangePassword;
    private Long lastLoginAt;
    private Long createdAt;
    private Long updatedAt;

    @Override
    public String toString() {
        return "AppUser{id=" + id + ", username='" + username + "', mustChangePassword="
                + mustChangePassword + "}";
    }
}
