package com.versestudio.insights.api;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.insights.application.Insights;
import com.versestudio.insights.application.InsightsService;
import com.versestudio.insights.application.ReflectionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Creative Insights (ADR 0010). */
@RestController
@RequestMapping("/api/v1/insights")
public class InsightsController {

    public record ReflectionRequest(@Size(max = 64) String zone) {
    }

    private final InsightsService insights;
    private final ReflectionService reflections;

    public InsightsController(InsightsService insights, ReflectionService reflections) {
        this.insights = insights;
        this.reflections = reflections;
    }

    /** A few sentences from the companion on the last 30 days (INS-11). Nothing is stored. */
    @PostMapping("/reflection")
    public ApiResponse<ReflectionService.Reflection> reflect(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                             @Valid @RequestBody(required = false) ReflectionRequest body) {
        return ApiResponse.ok(reflections.reflect(owner.id(), zone(body == null ? null : body.zone())));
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
