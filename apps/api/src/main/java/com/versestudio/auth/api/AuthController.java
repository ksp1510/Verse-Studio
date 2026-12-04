package com.versestudio.auth.api;

import com.versestudio.auth.application.AuthService;
import com.versestudio.auth.application.CurrentUser;
import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Logout is handled by Spring Security at POST /api/v1/auth/logout (see SecurityConfig). */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** Issues the XSRF-TOKEN cookie. Clients call it before their first state-changing request. */
    @GetMapping("/csrf")
    public ApiResponse<CsrfTokenResponse> csrf(CsrfToken token) {
        token.getToken(); // loads the deferred token so the cookie is written
        return ApiResponse.ok(new CsrfTokenResponse(token.getHeaderName()));
    }

    @PostMapping("/login")
    public ApiResponse<CurrentUser> login(@Valid @RequestBody LoginRequest body,
                                          HttpServletRequest request, HttpServletResponse response) {
        return ApiResponse.ok(authService.login(body.email(), body.password(), request, response));
    }

    @GetMapping("/me")
    public ApiResponse<CurrentUser> me(@AuthenticationPrincipal VerseUserPrincipal principal) {
        return ApiResponse.ok(authService.currentUser(principal));
    }
}
