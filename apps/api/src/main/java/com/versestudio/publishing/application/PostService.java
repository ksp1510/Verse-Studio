package com.versestudio.publishing.application;

import com.versestudio.common.audit.AuditLogService;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.common.error.RevisionConflictException;
import com.versestudio.common.event.DesignDeletedEvent;
import com.versestudio.design.application.DesignService;
import com.versestudio.design.domain.Design;
import com.versestudio.poems.application.PoemService;
import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemDeletedEvent;
import com.versestudio.publishing.domain.Engagement;
import com.versestudio.publishing.domain.Post;
import com.versestudio.publishing.infrastructure.PostRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.context.event.EventListener;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/** Posts being prepared for Instagram (ADR 0009 §1). */
@Service
public class PostService {

    private static final String POST = "Post";
    static final Pattern INSTAGRAM_URL = Pattern.compile("^https://(www\\.)?instagram\\.com/\\S{1,300}$");

    /** What a post says and shows; the date is separate (changing it keeps an approval). */
    public record Content(String designId, Post.Kind kind, String caption, List<String> hashtags, String altText,
                          Instant scheduledAt, List<String> slideAltTexts) {

        public Content(String designId, Post.Kind kind, String caption, List<String> hashtags, String altText,
                       Instant scheduledAt) {
            this(designId, kind, caption, hashtags, altText, scheduledAt, null);
        }
    }

    private final PostRepository posts;
    private final PoemService poems;
    private final DesignService designs;
    private final AuditLogService audit;
    private final Clock clock;

    public PostService(PostRepository posts, PoemService poems, DesignService designs, AuditLogService audit,
                       Clock clock) {
        this.posts = posts;
        this.poems = poems;
        this.designs = designs;
        this.audit = audit;
        this.clock = clock;
    }

    /** Every post, or those dated within {@code [from, to)} for the calendar. */
    public List<Post> list(String userId, Instant from, Instant to) {
        if (from == null || to == null) {
            return posts.findByUserIdOrderByUpdatedAtDesc(userId);
        }
        return posts.findScheduled(userId, from, to);
    }

    public Post get(String userId, String postId) {
        return posts.findByIdAndUserId(postId, userId).orElseThrow(() -> new ResourceNotFoundException(POST));
    }

    public Post create(String userId, String poemId, String designId, Post.Kind kind, Instant scheduledAt) {
        Poem poem = poems.get(userId, poemId);
        if (poem.isTrashed()) {
            throw new ResourceNotFoundException("Poem");
        }
        checkDesign(userId, poemId, designId);
        Post saved = posts.save(new Post(userId, poemId, designId, kind == null ? Post.Kind.FEED : kind, scheduledAt));
        audit.record(userId, "post.created", "post", saved.getId(), Map.of("poemId", poemId));
        return saved;
    }

    public Post update(String userId, String postId, Content content, long expectedRevision) {
        Post post = get(userId, postId);
        if (post.getRevision() != expectedRevision) {
            throw new RevisionConflictException(POST, expectedRevision, post.getRevision());
        }
        checkDesign(userId, post.getPoemId(), content.designId());
        List<String> tags = Hashtags.normalise(content.hashtags());
        List<String> invalid = tags.stream().filter(t -> !Hashtags.valid(t)).toList();
        if (!invalid.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "Hashtags can only have letters, numbers and underscores: #" + invalid.getFirst());
        }
        if (tags.size() > Hashtags.MAX_HASHTAGS) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Instagram allows at most 30 hashtags.");
        }
        String caption = content.caption() == null ? "" : content.caption().strip();
        if (Hashtags.length(Hashtags.postText(caption, tags)) > Hashtags.MAX_CAPTION) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "The caption and hashtags are longer than Instagram's 2,200 characters.");
        }
        // Null (older clients) keeps the slides' alt text; trailing empty ones aren't kept.
        List<String> slides = content.slideAltTexts() == null ? post.getSlideAltTexts()
                : content.slideAltTexts().stream().map(t -> t == null ? "" : t.strip()).toList();
        int last = slides.size();
        while (last > 0 && slides.get(last - 1).isEmpty()) {
            last--;
        }
        post.edit(content.designId(), content.kind(), caption, tags,
                content.altText() == null ? "" : content.altText().strip(), slides.subList(0, last),
                content.scheduledAt());
        return save(post, expectedRevision);
    }

    public Post approve(String userId, String postId) {
        Post post = get(userId, postId);
        post.approve();
        Post saved = save(post, post.getRevision());
        audit.record(userId, "post.approved", "post", postId, Map.of());
        return saved;
    }

    public Post markPosted(String userId, String postId, String postUrl) {
        String url = postUrl == null || postUrl.isBlank() ? null : postUrl.strip();
        if (url != null && !INSTAGRAM_URL.matcher(url).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "The link should be an Instagram link (https://www.instagram.com/…).");
        }
        Post post = get(userId, postId);
        post.markPosted(Instant.now(clock), url);
        Post saved = save(post, post.getRevision());
        audit.record(userId, "post.posted", "post", postId, Map.of());
        return saved;
    }

    public Post reopen(String userId, String postId) {
        Post post = get(userId, postId);
        post.reopen();
        return save(post, post.getRevision());
    }

    public Post recordEngagement(String userId, String postId, Integer likes, Integer comments, Integer saves,
                                 Integer reach) {
        Post post = get(userId, postId);
        post.recordEngagement(new Engagement(likes, comments, saves, reach, Instant.now(clock)));
        return save(post, post.getRevision());
    }

    public void delete(String userId, String postId) {
        posts.delete(get(userId, postId));
        audit.record(userId, "post.deleted", "post", postId, Map.of());
    }

    @EventListener
    void onPoemDeleted(PoemDeletedEvent event) {
        posts.deleteByUserIdAndPoemId(event.userId(), event.poemId());
    }

    @EventListener
    void onDesignDeleted(DesignDeletedEvent event) {
        for (Post post : posts.findByUserIdAndDesignId(event.userId(), event.designId())) {
            post.designRemoved();
            posts.save(post);
        }
    }

    private void checkDesign(String userId, String poemId, String designId) {
        if (designId == null) {
            return;
        }
        Design design = designs.get(userId, designId);
        if (!design.getPoemId().equals(poemId)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "The image must be a design of this post's poem.");
        }
    }

    private Post save(Post post, long expectedRevision) {
        try {
            return posts.save(post);
        } catch (OptimisticLockingFailureException ex) {
            throw new RevisionConflictException(POST, expectedRevision, get(post.getUserId(), post.getId()).getRevision());
        }
    }
}
