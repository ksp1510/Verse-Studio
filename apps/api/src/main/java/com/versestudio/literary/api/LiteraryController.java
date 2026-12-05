package com.versestudio.literary.api;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.literary.application.AnalysisService;
import com.versestudio.literary.domain.Analysis;
import java.time.Instant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Analysis, proposals and inspiration (ADR 0007). */
@RestController
@RequestMapping("/api/v1/literary")
public class LiteraryController {

    /** @param current false when the poem's title or text changed since the analysis */
    public record AnalysisResponse(Analysis analysis, String model, Instant createdAt, boolean current) {

        static AnalysisResponse from(AnalysisService.Kept kept) {
            return new AnalysisResponse(kept.analysis(), kept.model(), kept.createdAt(), kept.current());
        }
    }

    private final AnalysisService analyses;

    public LiteraryController(AnalysisService analyses) {
        this.analyses = analyses;
    }

    /** The kept analysis, or {@code data: null} when the poem hasn't been analysed. */
    @GetMapping("/poems/{id}/analysis")
    public ApiResponse<AnalysisResponse> analysis(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                  @PathVariable String id) {
        return ApiResponse.ok(analyses.get(owner.id(), id).map(AnalysisResponse::from).orElse(null));
    }

    @PostMapping("/poems/{id}/analysis")
    public ApiResponse<AnalysisResponse> analyse(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                 @PathVariable String id) {
        return ApiResponse.ok(AnalysisResponse.from(analyses.analyse(owner.id(), id)));
    }
}
