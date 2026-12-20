package com.versestudio.literary.application;

import com.versestudio.common.error.DomainException;
import com.versestudio.common.event.ConversationDeletedEvent;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.literary.domain.Proposal;
import com.versestudio.literary.infrastructure.ProposalRepository;
import com.versestudio.poems.application.PoemService;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemContent;
import com.versestudio.poems.domain.PoemKind;
import com.versestudio.poems.domain.PoemStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Revisions and new poems the companion proposes (ADR 0007 §4). The companion can only
 * propose; the writer applies. Applying a revision keeps the replaced text as a version.
 */
@Service
public class ProposalService {

    public static final int MAX_TITLE = 200;
    public static final int MAX_BODY = 20_000;
    public static final int MAX_NOTE = 1_000;
    private static final Pattern LANGUAGE = Pattern.compile("^[a-z]{2,3}(-[A-Za-z0-9]{2,8})*$");
    private static final String PROPOSAL = "Proposal";

    /** Why a proposal couldn't be made; the model is told. */
    public static class Rejected extends RuntimeException {
        public Rejected(String reason) {
            super(reason);
        }
    }

    /**
     * A proposal as the writer sees it.
     *
     * @param poemChanged REVISION, still pending: the poem was edited since it was proposed
     * @param current     REVISION: the poem's title and text now, to show what would change; null otherwise
     */
    public record View(Proposal proposal, boolean poemChanged, Current current) {
    }

    public record Current(String title, String body, long revision) {
    }

    private final ProposalRepository proposals;
    private final PoetryQueryService poemsVisible;
    private final PoemService poems;
    private final LiteraryAccess access;
    private final Clock clock;

    public ProposalService(ProposalRepository proposals, PoetryQueryService poemsVisible, PoemService poems,
                           LiteraryAccess access, Clock clock) {
        this.proposals = proposals;
        this.poemsVisible = poemsVisible;
        this.poems = poems;
        this.access = access;
        this.clock = clock;
    }

    /** A new version of a poem the companion can see. A newer one replaces an older pending one in the same conversation. */
    public Proposal proposeRevision(String userId, String conversationId, String poemId, String title, String body,
                                    String note) {
        var visible = poemsVisible.find(userId, poemId)
                .orElseThrow(() -> new Rejected("There is no poem with that id that you can see."));
        String newTitle = title == null || title.isBlank() ? visible.title() : title.strip();
        String newBody = clean(body);
        checkSizes(newTitle, newBody, note);
        if (newTitle.equals(visible.title()) && newBody.equals(visible.body())) {
            throw new Rejected("That's the poem exactly as it is: nothing would change.");
        }
        long revision = poems.get(userId, poemId).getRevision();
        Instant now = Instant.now(clock);
        for (Proposal older : proposals.findByUserIdAndConversationIdAndPoemIdAndKindAndStatus(userId, conversationId,
                poemId, Proposal.Kind.REVISION, Proposal.Status.PENDING)) {
            proposals.save(older.with(Proposal.Status.DISMISSED, null, now));
        }
        return proposals.save(new Proposal(null, userId, conversationId, Proposal.Kind.REVISION, poemId, newTitle,
                newBody, visible.language(), strip(note), revision, Proposal.Status.PENDING, null, now, now));
    }

    /** A poem that doesn't exist yet: a translation, a variation, a draft. */
    public Proposal proposeNewPoem(String userId, String conversationId, String title, String body, String language,
                                   String note, String sourcePoemId) {
        if (sourcePoemId != null && !sourcePoemId.isBlank() && poemsVisible.find(userId, sourcePoemId).isEmpty()) {
            throw new Rejected("There is no poem with that source id that you can see.");
        }
        String newTitle = title == null ? "" : title.strip();
        String newBody = clean(body);
        checkSizes(newTitle, newBody, note);
        if (newBody.isBlank()) {
            throw new Rejected("The poem's text is empty.");
        }
        String lang = language == null || language.isBlank() ? null : language.strip().toLowerCase();
        if (lang != null && !LANGUAGE.matcher(lang).matches()) {
            throw new Rejected("'language' must be a code such as en, gu or hi.");
        }
        Instant now = Instant.now(clock);
        return proposals.save(new Proposal(null, userId, conversationId, Proposal.Kind.NEW_POEM,
                sourcePoemId == null || sourcePoemId.isBlank() ? null : sourcePoemId, newTitle, newBody, lang,
                strip(note), null, Proposal.Status.PENDING, null, now, now));
    }

    /** Pending and applied proposals in a conversation, newest first. */
    public List<View> list(String userId, String conversationId) {
        return proposals.findByUserIdAndConversationIdAndStatusInOrderByCreatedAtDesc(userId, conversationId,
                        List.of(Proposal.Status.PENDING, Proposal.Status.APPLIED))
                .stream().map(p -> view(userId, p)).toList();
    }

    /**
     * Applies a proposal. A revision needs the poem's revision the writer has (the browser
     * syncs first), else REVISION_CONFLICT; a poem kept away or trashed since is not found.
     */
    public View apply(String userId, String id, Long expectedRevision) {
        access.checkEnabled(userId);
        Proposal proposal = pending(userId, id);
        Instant now = Instant.now(clock);
        if (proposal.kind() == Proposal.Kind.REVISION) {
            poemsVisible.find(userId, proposal.poemId()).orElseThrow(() -> new ResourceNotFoundException("Poem"));
            if (expectedRevision == null) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "expectedRevision is required for a revision.");
            }
            Poem poem = poems.applyCompanionEdit(userId, proposal.poemId(), proposal.title(), proposal.body(),
                    expectedRevision);
            return view(userId, proposals.save(proposal.with(Proposal.Status.APPLIED, poem.getId(), now)));
        }
        // A translation or variation of a story is a story: it takes the original's kind.
        PoemKind kind = proposal.poemId() == null ? null
                : poemsVisible.find(userId, proposal.poemId()).map(PoetryQueryService.PoemDetail::kind).orElse(null);
        Poem created = poems.create(userId, new PoemContent(proposal.title(), proposal.body(), proposal.language(),
                PoemStatus.DRAFT, List.of(), null, kind));
        return view(userId, proposals.save(proposal.with(Proposal.Status.APPLIED, created.getId(), now)));
    }

    public void dismiss(String userId, String id) {
        Proposal proposal = pending(userId, id);
        proposals.save(proposal.with(Proposal.Status.DISMISSED, null, Instant.now(clock)));
    }

    @EventListener
    void onConversationDeleted(ConversationDeletedEvent event) {
        proposals.deleteByUserIdAndConversationId(event.userId(), event.conversationId());
    }

    private Proposal pending(String userId, String id) {
        Proposal proposal = proposals.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException(PROPOSAL));
        if (proposal.status() != Proposal.Status.PENDING) {
            throw new DomainException(ErrorCode.PROPOSAL_CLOSED, proposal.status() == Proposal.Status.APPLIED
                    ? "This proposal was already applied." : "This proposal was dismissed.");
        }
        return proposal;
    }

    private View view(String userId, Proposal proposal) {
        if (proposal.kind() != Proposal.Kind.REVISION) {
            return new View(proposal, false, null);
        }
        var visible = poemsVisible.find(userId, proposal.poemId());
        if (visible.isEmpty()) {
            return new View(proposal, false, null);
        }
        long revision = poems.get(userId, proposal.poemId()).getRevision();
        boolean changed = proposal.status() == Proposal.Status.PENDING
                && proposal.basedOnRevision() != null && revision != proposal.basedOnRevision();
        return new View(proposal, changed, new Current(visible.get().title(), visible.get().body(), revision));
    }

    private static void checkSizes(String title, String body, String note) {
        if (title.length() > MAX_TITLE) {
            throw new Rejected("Keep the title under " + MAX_TITLE + " characters.");
        }
        if (body.length() > MAX_BODY) {
            throw new Rejected("The poem is too long to propose (over " + MAX_BODY + " characters).");
        }
        if (note != null && note.length() > MAX_NOTE) {
            throw new Rejected("Keep the note under " + MAX_NOTE + " characters.");
        }
    }

    private static String clean(String body) {
        return body == null ? "" : body.replace("\r\n", "\n").replace('\r', '\n').strip();
    }

    private static String strip(String text) {
        return text == null ? "" : text.strip();
    }
}
