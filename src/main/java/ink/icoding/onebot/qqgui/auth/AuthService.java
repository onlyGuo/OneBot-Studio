package ink.icoding.onebot.qqgui.auth;

import ink.icoding.onebot.qqgui.api.ApiException;
import ink.icoding.onebot.qqgui.persistence.entity.AppUser;
import ink.icoding.onebot.qqgui.persistence.mapper.AppUserMapper;
import ink.icoding.smartmybatis.entity.expression.Where;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.ConcurrentHashMap;

@Service
public class AuthService {
    private static final int MAX_FAILURES = 8;
    private static final long FAILURE_WINDOW_MS = 10 * 60 * 1000L;

    private final AppUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final String dummyPasswordHash;
    private final ConcurrentHashMap<String, FailureWindow> failures = new ConcurrentHashMap<>();

    public AuthService(AppUserMapper userMapper, PasswordEncoder passwordEncoder, SessionService sessionService) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
        this.dummyPasswordHash = passwordEncoder.encode("timing-only-password-value");
    }

    @Transactional
    public SessionService.Principal login(String username, String password, HttpServletRequest request,
                                          HttpServletResponse response) {
        String key = request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
        ensureNotThrottled(key);
        String normalized = username == null ? "" : username.trim();
        AppUser user = userMapper.selectFirst(Where.where(AppUser::getUsername).eq(normalized));
        boolean matches = passwordEncoder.matches(password == null ? "" : password,
                user == null ? dummyPasswordHash : user.getPasswordHash());
        if (user == null || !matches) {
            recordFailure(key);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "用户名或密码错误");
        }
        failures.remove(key);
        long now = System.currentTimeMillis();
        user.setLastLoginAt(now);
        user.setUpdatedAt(now);
        userMapper.updateById(user);
        return sessionService.create(user, request, response);
    }

    @Transactional
    public SessionService.Principal changePassword(SessionService.Principal principal, String currentPassword,
                                                    String newPassword, HttpServletRequest request,
                                                    HttpServletResponse response) {
        AppUser user = userMapper.selectById(principal.id());
        if (user == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_INVALID", "登录会话已失效");
        if (!passwordEncoder.matches(currentPassword == null ? "" : currentPassword, user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CURRENT_PASSWORD", "当前密码错误");
        }
        PasswordPolicy.validate(newPassword);
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_UNCHANGED", "新密码不能与当前密码相同");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        user.setUpdatedAt(System.currentTimeMillis());
        userMapper.updateById(user);
        sessionService.invalidateUser(user.getId());
        return sessionService.create(user, request, response);
    }

    private void ensureNotThrottled(String key) {
        long now = System.currentTimeMillis();
        FailureWindow window = failures.get(key);
        if (window != null && now - window.startedAt() < FAILURE_WINDOW_MS && window.count() >= MAX_FAILURES) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_THROTTLED", "登录失败次数过多，请稍后再试");
        }
        if (window != null && now - window.startedAt() >= FAILURE_WINDOW_MS) failures.remove(key, window);
    }

    private void recordFailure(String key) {
        long now = System.currentTimeMillis();
        failures.compute(key, (ignored, current) -> current == null || now - current.startedAt() >= FAILURE_WINDOW_MS
                ? new FailureWindow(now, 1) : new FailureWindow(current.startedAt(), current.count() + 1));
    }

    private record FailureWindow(long startedAt, int count) {
    }
}
