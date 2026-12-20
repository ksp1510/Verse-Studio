package com.versestudio.design.application;

import com.versestudio.common.audit.AuditLogService;
import com.versestudio.common.event.DesignDeletedEvent;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.common.error.RevisionConflictException;
import com.versestudio.design.domain.Design;
import com.versestudio.design.domain.DesignBrand;
import com.versestudio.design.domain.DesignStyle;
import com.versestudio.design.infrastructure.DesignBrandRepository;
import com.versestudio.design.infrastructure.DesignRepository;
import com.versestudio.poems.application.PoemService;
import com.versestudio.poems.domain.Poem;
import com.versestudio.poems.domain.PoemDeletedEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/** Designs and the brand kit (ADR 0008 §3). Every design belongs to one of the writer's poems. */
@Service
public class DesignService {

    private static final String DESIGN = "Design";

    private final DesignRepository designs;
    private final DesignBrandRepository brands;
    private final PoemService poems;
    private final AuditLogService audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public DesignService(DesignRepository designs, DesignBrandRepository brands, PoemService poems,
                         AuditLogService audit, Clock clock, ApplicationEventPublisher events) {
        this.designs = designs;
        this.brands = brands;
        this.poems = poems;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    public List<Design> list(String userId, String poemId) {
        return poemId == null || poemId.isBlank()
                ? designs.findByUserIdOrderByUpdatedAtDesc(userId)
                : designs.findByUserIdAndPoemIdOrderByUpdatedAtDesc(userId, poemId);
    }

    public Design get(String userId, String designId) {
        return designs.findByIdAndUserId(designId, userId).orElseThrow(() -> new ResourceNotFoundException(DESIGN));
    }

    /**
     * A new design of a poem that isn't in the trash. Without a style, it takes the
     * Paper template in the brand kit's font; without a name, the poem's title.
     */
    public Design create(String userId, String poemId, String name, Design.Format format, String template,
                         DesignStyle style) {
        Poem poem = poems.get(userId, poemId);
        if (poem.isTrashed()) {
            throw new ResourceNotFoundException("Poem");
        }
        DesignBrand brand = brand(userId);
        DesignStyle chosen = style != null ? style : DesignStyle.paper().withFont(brand.font());
        String title = name != null && !name.isBlank() ? name.strip()
                : poem.getTitle().isBlank() ? "Untitled design" : poem.getTitle();
        Design saved = designs.save(new Design(userId, poemId, title, format == null ? Design.Format.PORTRAIT : format,
                template == null || template.isBlank() ? brand.template() : template, chosen, null));
        audit.record(userId, "design.created", "design", saved.getId(), Map.of("poemId", poemId));
        return saved;
    }

    public Design update(String userId, String designId, String name, Design.Format format, String template,
                         DesignStyle style, List<Integer> lines, long expectedRevision) {
        return update(userId, designId, name, format, template, style, lines, expectedRevision, null);
    }

    /** @param carousel null (older clients) leaves it as it is */
    public Design update(String userId, String designId, String name, Design.Format format, String template,
                         DesignStyle style, List<Integer> lines, long expectedRevision, Boolean carousel) {
        Design design = get(userId, designId);
        if (design.getRevision() != expectedRevision) {
            throw new RevisionConflictException(DESIGN, expectedRevision, design.getRevision());
        }
        design.update(name.strip(), format, template, style, lines);
        if (carousel != null) {
            design.setCarousel(carousel);
        }
        try {
            return designs.save(design);
        } catch (OptimisticLockingFailureException ex) {
            throw new RevisionConflictException(DESIGN, expectedRevision, get(userId, designId).getRevision());
        }
    }

    public Design duplicate(String userId, String designId) {
        Design original = get(userId, designId);
        Design copy = designs.save(new Design(userId, original.getPoemId(), copyName(original.getName()),
                original.getFormat(), original.getTemplate(), original.getStyle(), original.getLines()));
        if (original.isCarousel()) {
            copy.setCarousel(true);
            copy = designs.save(copy);
        }
        audit.record(userId, "design.created", "design", copy.getId(), Map.of("poemId", original.getPoemId()));
        return copy;
    }

    public void delete(String userId, String designId) {
        Design design = get(userId, designId);
        designs.delete(design);
        audit.record(userId, "design.deleted", "design", designId, Map.of());
        events.publishEvent(new DesignDeletedEvent(userId, designId));
    }

    public DesignBrand brand(String userId) {
        return brands.findById(userId).orElseGet(() -> DesignBrand.empty(userId));
    }

    public DesignBrand saveBrand(String userId, String signature, List<String> palette, DesignStyle.Font font,
                                 String template) {
        return brands.save(new DesignBrand(userId, signature == null ? "" : signature.strip(),
                palette == null ? List.of() : palette.stream().map(c -> c.toLowerCase()).distinct().toList(),
                font == null ? DesignStyle.Font.SERIF : font, template == null || template.isBlank() ? "PAPER" : template,
                Instant.now(clock)));
    }

    @EventListener
    void onPoemDeleted(PoemDeletedEvent event) {
        designs.deleteByUserIdAndPoemId(event.userId(), event.poemId());
    }

    private static String copyName(String name) {
        String copy = name + " (copy)";
        return copy.length() > 100 ? copy.substring(0, 100) : copy;
    }
}
