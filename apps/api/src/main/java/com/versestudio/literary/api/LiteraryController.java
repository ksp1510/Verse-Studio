package com.versestudio.literary.api;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.literary.application.AnalysisService;
import com.versestudio.literary.domain.Analysis;
import com.versestudio.literary.application.InspirationService;
import com.versestudio.literary.application.ProposalService;
import com.versestudio.literary.domain.InspirationSet;
import com.versestudio.literary.domain.Proposal;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    /**
     * A proposal as the writer sees it.
     *
     * @param poemChanged a pending revision whose poem was edited since it was proposed
     * @param current     for a revision: the poem's title, text and revision now (to show what would change)
     */
    public record ProposalResponse(String id, String conversationId, Proposal.Kind kind, String poemId, String title,
                                   String body, String language, String note, Proposal.Status status,
                                   String resultPoemId, boolean poemChanged, ProposalService.Current current,
                                   Instant createdAt) {

        static ProposalResponse from(ProposalService.View view) {
            Proposal p = view.proposal();
            return new ProposalResponse(p.id(), p.conversationId(), p.kind(), p.poemId(), p.title(), p.body(),
                    p.language(), p.note(), p.status(), p.resultPoemId(), view.poemChanged(), view.current(),
                    p.createdAt());
        }
    }

    /** @param expectedRevision for a revision: the poem's revision the writer has */
    public record ApplyRequest(Long expectedRevision) {
    }

    /** @param prompts empty until the first set is made */
    public record InspirationResponse(List<InspirationSet.Prompt> prompts, Instant createdAt) {

        static InspirationResponse from(InspirationSet set) {
            return new InspirationResponse(set.prompts(), set.createdAt());
        }
    }

    private final AnalysisService analyses;
    private final ProposalService proposals;
    private final InspirationService inspiration;

    public LiteraryController(AnalysisService analyses, ProposalService proposals, InspirationService inspiration) {
        this.analyses = analyses;
        this.proposals = proposals;
        this.inspiration = inspiration;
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

    @GetMapping("/proposals")
    public ApiResponse<List<ProposalResponse>> proposals(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                         @RequestParam String conversationId) {
        return ApiResponse.ok(proposals.list(owner.id(), conversationId).stream().map(ProposalResponse::from).toList());
    }

    @PostMapping("/proposals/{id}/apply")
    public ApiResponse<ProposalResponse> apply(@AuthenticationPrincipal VerseUserPrincipal owner,
                                               @PathVariable String id,
                                               @RequestBody(required = false) ApplyRequest request) {
        return ApiResponse.ok(ProposalResponse.from(
                proposals.apply(owner.id(), id, request == null ? null : request.expectedRevision())));
    }

    @PostMapping("/proposals/{id}/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dismiss(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id) {
        proposals.dismiss(owner.id(), id);
    }

    /** The last set of prompts, or {@code data: null}. Free. */
    @GetMapping("/inspiration")
    public ApiResponse<InspirationResponse> inspiration(@AuthenticationPrincipal VerseUserPrincipal owner) {
        return ApiResponse.ok(inspiration.latest(owner.id()).map(InspirationResponse::from).orElse(null));
    }

    @PostMapping("/inspiration")
    public ApiResponse<InspirationResponse> newInspiration(@AuthenticationPrincipal VerseUserPrincipal owner) {
        return ApiResponse.ok(InspirationResponse.from(inspiration.generate(owner.id())));
    }
}
