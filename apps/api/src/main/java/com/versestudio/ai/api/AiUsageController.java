package com.versestudio.ai.api;

import com.versestudio.ai.application.AiGateway;
import com.versestudio.ai.application.UsageSummary;
import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** This month's companion usage and budget (ADR 0005 §8). */
@RestController
@RequestMapping("/api/v1/companion")
public class AiUsageController {

    private final AiGateway gateway;

    public AiUsageController(AiGateway gateway) {
        this.gateway = gateway;
    }

    @GetMapping("/usage")
    public ApiResponse<UsageSummary> usage(@AuthenticationPrincipal VerseUserPrincipal owner) {
        return ApiResponse.ok(gateway.usage(owner.id()));
    }
}
