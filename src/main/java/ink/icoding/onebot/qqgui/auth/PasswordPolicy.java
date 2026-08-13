package ink.icoding.onebot.qqgui.auth;

import ink.icoding.onebot.qqgui.api.ApiException;
import org.springframework.http.HttpStatus;

public final class PasswordPolicy {
    private PasswordPolicy() {
    }

    public static void validate(String password) {
        if (password == null || password.length() < 12 || password.length() > 256) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD", "新密码长度必须为 12 到 256 个字符");
        }
        int classes = 0;
        if (password.chars().anyMatch(Character::isLowerCase)) classes++;
        if (password.chars().anyMatch(Character::isUpperCase)) classes++;
        if (password.chars().anyMatch(Character::isDigit)) classes++;
        if (password.chars().anyMatch(value -> !Character.isLetterOrDigit(value))) classes++;
        if (classes < 3) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD", "新密码需包含大小写字母、数字、特殊字符中的至少三类");
        }
    }
}
