package ink.icoding.onebot.qqgui.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
public class AuthInterceptor implements HandlerInterceptor {
    private final SessionService sessionService;

    public AuthInterceptor(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if ("/api/auth/login".equals(path) || "/api/auth/session".equals(path)) return true;

        SessionService.Principal principal = sessionService.resolve(request).orElse(null);
        if (principal == null) {
            sessionService.expireCookie(response, request.isSecure());
            writeError(response, 401, "AUTHENTICATION_REQUIRED", "请先登录");
            return false;
        }
        request.setAttribute(SessionService.REQUEST_PRINCIPAL, principal);
        if (principal.mustChangePassword() && !path.startsWith("/api/auth/")) {
            writeError(response, 428, "PASSWORD_CHANGE_REQUIRED", "首次登录必须修改密码");
            return false;
        }
        return true;
    }

    private void writeError(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }
}
