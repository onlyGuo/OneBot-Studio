package ink.icoding.onebot.qqgui.auth;

import ink.icoding.onebot.qqgui.api.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;
    private final SessionService sessionService;

    public AuthController(AuthService authService, SessionService sessionService) {
        this.authService = authService;
        this.sessionService = sessionService;
    }

    @GetMapping("/session")
    public AuthSessionResponse session(HttpServletRequest request) {
        return sessionService.resolve(request).map(AuthSessionResponse::authenticated)
                .orElseGet(AuthSessionResponse::anonymous);
    }

    @PostMapping("/login")
    public AuthSessionResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request,
                                     HttpServletResponse response) {
        return AuthSessionResponse.authenticated(authService.login(body.username(), body.password(), request, response));
    }

    @PostMapping("/logout")
    public AuthSessionResponse logout(HttpServletRequest request, HttpServletResponse response) {
        sessionService.invalidate(request, response);
        return AuthSessionResponse.anonymous();
    }

    @PostMapping("/change-password")
    public AuthSessionResponse changePassword(@Valid @RequestBody ChangePasswordRequest body,
                                              HttpServletRequest request, HttpServletResponse response) {
        if (body.confirmPassword() != null && !body.newPassword().equals(body.confirmPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_CONFIRMATION_MISMATCH", "两次输入的新密码不一致");
        }
        SessionService.Principal principal = requiredPrincipal(request);
        return AuthSessionResponse.authenticated(authService.changePassword(principal, body.currentPassword(),
                body.newPassword(), request, response));
    }

    private SessionService.Principal requiredPrincipal(HttpServletRequest request) {
        Object value = request.getAttribute(SessionService.REQUEST_PRINCIPAL);
        if (value instanceof SessionService.Principal principal) return principal;
        throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "请先登录");
    }

    public record LoginRequest(@NotBlank @Size(max = 100) String username,
                               @NotBlank @Size(max = 256) String password) {
    }

    public record ChangePasswordRequest(@NotBlank @Size(max = 256) String currentPassword,
                                        @NotBlank @Size(min = 12, max = 256) String newPassword,
                                        @Size(max = 256) String confirmPassword) {
    }

    public record UserView(long id, String username) {
    }

    public record AuthSessionResponse(boolean authenticated, boolean mustChangePassword, UserView user) {
        static AuthSessionResponse anonymous() {
            return new AuthSessionResponse(false, false, null);
        }

        static AuthSessionResponse authenticated(SessionService.Principal principal) {
            return new AuthSessionResponse(true, principal.mustChangePassword(),
                    new UserView(principal.id(), principal.username()));
        }
    }
}
