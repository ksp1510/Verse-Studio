package com.versestudio.auth.application;

import com.versestudio.common.audit.AuditLogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;

@Component
public class AuditingLogoutHandler implements LogoutHandler {

    private final AuditLogService audit;

    public AuditingLogoutHandler(AuditLogService audit) {
        this.audit = audit;
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof VerseUserPrincipal principal) {
            audit.record(principal.id(), "auth.logout", "session", null, Map.of());
        }
    }
}
