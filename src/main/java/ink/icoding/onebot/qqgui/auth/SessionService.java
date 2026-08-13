package ink.icoding.onebot.qqgui.auth;

import ink.icoding.onebot.qqgui.persistence.entity.AppUser;
import ink.icoding.onebot.qqgui.persistence.mapper.AppUserMapper;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SessionService {
    public static final String COOKIE_NAME = "ONEBOT_GUI_SESSION";
    public static final String REQUEST_PRINCIPAL = SessionService.class.getName() + ".principal";
    private static final Duration SESSION_LIFETIME = Duration.ofDays(7);

    private final AppUserMapper userMapper;
    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, SessionRecord> sessions = new ConcurrentHashMap<>();

    public SessionService(AppUserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public Principal create(AppUser user, HttpServletRequest request, HttpServletResponse response) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long now = System.currentTimeMillis();
        sessions.put(hash(token), new SessionRecord(user.getId(), now + SESSION_LIFETIME.toMillis()));
        setCookie(response, token, request.isSecure(), SESSION_LIFETIME);
        return principal(user);
    }

    public Optional<Principal> resolve(HttpServletRequest request) {
        String token = token(request);
        if (token == null) return Optional.empty();
        String key = hash(token);
        SessionRecord session = sessions.get(key);
        if (session == null) return Optional.empty();
        if (session.expiresAt() <= System.currentTimeMillis()) {
            sessions.remove(key, session);
            return Optional.empty();
        }
        AppUser user = userMapper.selectById(session.userId());
        if (user == null) {
            sessions.remove(key, session);
            return Optional.empty();
        }
        return Optional.of(principal(user));
    }

    public void invalidate(HttpServletRequest request, HttpServletResponse response) {
        String token = token(request);
        if (token != null) sessions.remove(hash(token));
        expireCookie(response, request.isSecure());
    }

    public void invalidateUser(long userId) {
        sessions.entrySet().removeIf(entry -> entry.getValue().userId() == userId);
    }

    public void expireCookie(HttpServletResponse response, boolean secure) {
        setCookie(response, "", secure, Duration.ZERO);
    }

    private void setCookie(HttpServletResponse response, String value, boolean secure, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path("/")
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String token(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private Principal principal(AppUser user) {
        return new Principal(user.getId(), user.getUsername(), Boolean.TRUE.equals(user.getMustChangePassword()));
    }

    private record SessionRecord(long userId, long expiresAt) {
    }

    public record Principal(long id, String username, boolean mustChangePassword) {
    }
}
