package com.versestudio.insights.api;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.insights.application.Insights;
import com.versestudio.insights.application.InsightsService;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Creative Insights (ADR 0010). */
@RestController
@RequestMapping("/api/v1/insights")
public class InsightsController {

    private final InsightsService insights;

    public InsightsController(InsightsService insights) {
        this.insights = insights;
    }

    @GetMapping
    public ApiResponse<Insights> get(@AuthenticationPrincipal VerseUserPrincipal owner,
                                     @RequestParam(required = false) String zone) {
        return ApiResponse.ok(insights.insights(owner.id(), zone(zone)));
    }

    static ZoneId zone(String zone) {
        if (zone == null || zone.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(zone);
        } catch (DateTimeException ex) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Unknown time zone: " + zone);
        }
    }
}
