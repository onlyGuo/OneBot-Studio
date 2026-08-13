package ink.icoding.onebot.qqgui.auth;

import ink.icoding.onebot.qqgui.persistence.entity.AppUser;
import ink.icoding.onebot.qqgui.persistence.mapper.AppUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;

@Component
public class InitialAdminInitializer {
    private static final Logger log = LoggerFactory.getLogger(InitialAdminInitializer.class);
    private static final char[] LOWER = "abcdefghijkmnopqrstuvwxyz".toCharArray();
    private static final char[] UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();
    private static final char[] DIGITS = "23456789".toCharArray();
    private static final char[] SYMBOLS = "!@#$%^&*_-+=?".toCharArray();
    private static final char[] ALL = (new String(LOWER) + new String(UPPER) + new String(DIGITS)
            + new String(SYMBOLS)).toCharArray();

    private final AppUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final SecureRandom random = new SecureRandom();

    public InitialAdminInitializer(AppUserMapper userMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public synchronized void createInitialAdminWhenEmpty() {
        if (userMapper.count() != 0) {
            return;
        }
        String password = generatePassword(32);
        long now = System.currentTimeMillis();
        AppUser user = new AppUser();
        user.setUsername("admin");
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setMustChangePassword(true);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userMapper.insert(user);

        log.warn("\n"
                + "================================================================================\n"
                + "  OneBot Studio 首次启动管理员已创建\n"
                + "  用户名: admin\n"
                + "  临时密码: {}\n"
                + "  登录后必须立即修改密码；此密码只会在首次创建用户时输出。\n"
                + "================================================================================", password);
    }

    private String generatePassword(int length) {
        char[] value = new char[length];
        value[0] = pick(LOWER);
        value[1] = pick(UPPER);
        value[2] = pick(DIGITS);
        value[3] = pick(SYMBOLS);
        for (int i = 4; i < value.length; i++) value[i] = pick(ALL);
        for (int i = value.length - 1; i > 0; i--) {
            int other = random.nextInt(i + 1);
            char swap = value[i];
            value[i] = value[other];
            value[other] = swap;
        }
        return new String(value);
    }

    private char pick(char[] source) {
        return source[random.nextInt(source.length)];
    }
}
