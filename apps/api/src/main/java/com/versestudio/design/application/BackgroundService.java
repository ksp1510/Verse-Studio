package com.versestudio.design.application;

import com.mongodb.client.gridfs.model.GridFSFile;
import com.versestudio.ai.application.AiCall;
import com.versestudio.ai.application.AiGateway;
import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.AiRequest;
import com.versestudio.ai.application.AiStreamListener;
import com.versestudio.ai.application.AiUnavailableException;
import com.versestudio.ai.application.ImageProvider;
import com.versestudio.ai.application.ModelTier;
import com.versestudio.ai.domain.AiPurpose;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.common.error.ResourceNotFoundException;
import com.versestudio.common.event.DesignDeletedEvent;
import com.versestudio.design.domain.BackgroundImage;
import com.versestudio.design.domain.BackgroundStyle;
import com.versestudio.design.domain.Design;
import com.versestudio.design.domain.DesignStyle;
import com.versestudio.design.infrastructure.DesignRepository;
import com.versestudio.memory.application.CompanionAccess;
import com.versestudio.poems.application.PoetryQueryService;
import com.versestudio.poems.domain.PoemDeletedEvent;
import com.versestudio.poems.domain.PoemKind;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Generated design backgrounds. The everyday model reads the piece and writes an image
 * prompt (so only that prompt, never the writer's words, goes to Google); Gemini paints
 * it; the picture is kept in GridFS, tagged with its owner, design and poem, and removed
 * with them. The text colour and a scrim are chosen so the words stay readable.
 */
@Service
public class BackgroundService {

    private static final Logger log = LoggerFactory.getLogger(BackgroundService.class);
    public static final int MAX_IDEA_LENGTH = 300;
    /** No words in the picture and room for the text, whatever the prompt writer said. */
    static final String GUARD = " No text, letters, words, numbers, signatures, logos or watermarks anywhere in the"
            + " image. Keep a calm, uncluttered, low-contrast area in the middle for overlaid text.";
    static final Map<Design.Format, String> RATIOS = Map.of(
            Design.Format.SQUARE, "1:1",
            Design.Format.PORTRAIT, "4:5",
            Design.Format.STORY, "9:16",
            Design.Format.LANDSCAPE, "16:9");

    /** An image to send: its bytes and type. */
    public record Picture(InputStream content, String mimeType, long length) {
    }

    record PromptReply(String prompt, String reason) {
    }

    private final DesignService designs;
    private final DesignRepository repository;
    private final PoetryQueryService poems;
    private final CompanionAccess companion;
    private final AiGateway gateway;
    private final GridFsTemplate files;
    private final JsonMapper json;
    private final String instructions;
    private final AiRequest.ResponseSchema schema;

    public BackgroundService(DesignService designs, DesignRepository repository, PoetryQueryService poems,
                             CompanionAccess companion, AiGateway gateway, GridFsTemplate files, JsonMapper json) {
        this.designs = designs;
        this.repository = repository;
        this.poems = poems;
        this.companion = companion;
        this.gateway = gateway;
        this.files = files;
        this.json = json;
        this.instructions = resource("design/background.md");
        this.schema = new AiRequest.ResponseSchema("design_background",
                json.readValue(resource("design/background.schema.json"), new TypeReference<Map<String, Object>>() { }));
    }

    /** Paints a new background for the design, replacing any earlier one. */
    public Design generate(String userId, String designId, String idea) {
        return generate(userId, designId, idea, null);
    }

    /** @param style a look chosen with one tap, or null to let the prompt writer choose */
    public Design generate(String userId, String designId, String idea, BackgroundStyle style) {
        if (!companion.allows(userId)) {
            throw new DomainException(ErrorCode.AI_DISABLED,
                    "The companion is switched off. Turn it on in Settings → Preferences.");
        }
        if (!gateway.imagesAvailable()) {
            throw new DomainException(ErrorCode.AI_DISABLED,
                    "Background images aren't set up on this server (they need a Gemini key).");
        }
        Design design = designs.get(userId, designId);
        var poem = poems.find(userId, design.getPoemId()).orElseThrow(() -> new ResourceNotFoundException("Poem"));
        String cleanIdea = idea == null || idea.isBlank() ? null : idea.strip();
        if (cleanIdea != null && cleanIdea.length() > MAX_IDEA_LENGTH) {
            cleanIdea = cleanIdea.substring(0, MAX_IDEA_LENGTH);
        }

        PromptReply reply = prompt(userId, design, poem, cleanIdea, style);
        ImageProvider.GeneratedImage image = gateway.image(
                new AiCall(userId, null, AiPurpose.DESIGN_BACKGROUND, ModelTier.EVERYDAY),
                reply.prompt().strip() + GUARD, RATIOS.get(design.getFormat()));
        Pictures.Kept kept = Pictures.prepare(image.bytes(), image.mimeType());
        return apply(userId, design, kept, cleanIdea, reply.reason() == null ? "" : reply.reason().strip(), style,
                false);
    }

    /** Uploads at most this large; the browser shrinks photos well below it first. */
    public static final int MAX_PHOTO_BYTES = 10 * 1024 * 1024;

    /** Puts the writer's own photo behind the text, replacing any earlier picture. Needs no AI. */
    public Design upload(String userId, String designId, byte[] bytes) {
        Design design = designs.get(userId, designId);
        if (bytes.length > MAX_PHOTO_BYTES) {
            throw new DomainException(ErrorCode.PAYLOAD_TOO_LARGE, "That photo is too large (10 MB at most).");
        }
        Pictures.Kept kept = Pictures.upload(bytes);
        if (kept == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "That file couldn't be read as a picture. Use a JPEG or PNG photo.");
        }
        return apply(userId, design, kept, null, "", null, true);
    }

    /** Keeps the picture and puts it behind the design's text, with readable text and scrim colours. */
    private Design apply(String userId, Design design, Pictures.Kept kept, String idea, String reason,
                         BackgroundStyle style, boolean photo) {
        String designId = design.getId();
        String imageId = store(userId, design, kept.bytes(), kept.mimeType());
        Readability.Choice choice = Readability.over(kept.averageColor());
        BackgroundImage picture = new BackgroundImage(imageId, kept.averageColor(), choice.scrimColor(),
                choice.scrimOpacity(), idea, reason, style, photo ? Boolean.TRUE : null);
        String[] previous = new String[1];
        Design saved;
        try {
            // The writer may have edited the design during the half minute of painting: apply to the latest copy.
            saved = applyToLatest(userId, designId, latest -> {
                previous[0] = latest.getBackgroundImage() == null ? null : latest.getBackgroundImage().imageId();
                DesignStyle look = latest.getStyle();
                String accent = Readability.reads(look.accentColor(), kept.averageColor(), choice.scrimColor(),
                        choice.scrimOpacity(), 3.0) ? look.accentColor() : choice.textColor();
                latest.setBackgroundImage(picture, withColors(look, choice.textColor(), accent));
            });
        } catch (RuntimeException ex) {
            deleteFile(imageId);
            throw ex;
        }
        if (previous[0] != null && !previous[0].equals(imageId)) {
            deleteFile(previous[0]);
        }
        return saved;
    }

    /** Loads the design, changes it and saves it; once more from a fresh copy if it changed meanwhile. */
    private Design applyToLatest(String userId, String designId, java.util.function.Consumer<Design> change) {
        for (int attempt = 1; ; attempt++) {
            Design latest = designs.get(userId, designId);
            change.accept(latest);
            try {
                return repository.save(latest);
            } catch (OptimisticLockingFailureException ex) {
                if (attempt == 2) {
                    throw ex;
                }
            }
        }
    }

    private static DesignStyle withColors(DesignStyle style, String text, String accent) {
        return new DesignStyle(style.font(), style.textScale(), style.lineHeight(), style.align(), style.background(),
                text, accent, style.frame(), style.showTitle(), style.showSignature());
    }

    /** Takes the picture away; the design shows its colours again. */
    public Design remove(String userId, String designId) {
        String[] removed = new String[1];
        Design saved = applyToLatest(userId, designId, latest -> {
            BackgroundImage image = latest.getBackgroundImage();
            removed[0] = image == null ? null : image.imageId();
            if (image != null) {
                // Text chosen for the picture may vanish on the plain colours: make it readable there again.
                DesignStyle style = latest.getStyle();
                latest.setBackgroundImage(null, withColors(style,
                        Contrast.readable(style.textColor(), style.background()),
                        Contrast.readable(style.accentColor(), style.background())));
            }
        });
        if (removed[0] != null) {
            deleteFile(removed[0]);
        }
        return saved;
    }

    public Design setScrim(String userId, String designId, double opacity) {
        return applyToLatest(userId, designId, latest -> {
            if (latest.getBackgroundImage() == null) {
                throw new ResourceNotFoundException("Background image");
            }
            latest.setBackgroundImage(latest.getBackgroundImage().withScrimOpacity(opacity), null);
        });
    }

    /** Gives a duplicated design its own copy of the original's picture. */
    public Design copy(String userId, String originalId, Design copy) {
        BackgroundImage image = designs.get(userId, originalId).getBackgroundImage();
        if (image == null) {
            return copy;
        }
        GridFSFile file = file(userId, image.imageId());
        if (file == null) {
            return copy;
        }
        try (InputStream in = files.getResource(file).getInputStream()) {
            String contentType = file.getMetadata() == null ? "image/jpeg" : file.getMetadata().getString("contentType");
            String newId = store(userId, copy, in.readAllBytes(), contentType == null ? "image/jpeg" : contentType);
            copy.setBackgroundImage(image.withImageId(newId), null);
            return repository.save(copy);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** One of the owner's pictures, for the browser to draw. */
    public Picture picture(String userId, String imageId) {
        GridFSFile file = file(userId, imageId);
        if (file == null) {
            throw new ResourceNotFoundException("Background image");
        }
        try {
            String contentType = file.getMetadata() == null ? null : file.getMetadata().getString("contentType");
            return new Picture(files.getResource(file).getInputStream(),
                    contentType == null ? "image/jpeg" : contentType, file.getLength());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    @EventListener
    void onDesignDeleted(DesignDeletedEvent event) {
        files.delete(Query.query(Criteria.where("metadata.userId").is(event.userId())
                .and("metadata.designId").is(event.designId())));
    }

    @EventListener
    void onPoemDeleted(PoemDeletedEvent event) {
        files.delete(Query.query(Criteria.where("metadata.userId").is(event.userId())
                .and("metadata.poemId").is(event.poemId())));
    }

    private PromptReply prompt(String userId, Design design, PoetryQueryService.PoemDetail poem, String idea,
                               BackgroundStyle style) {
        List<String> lines = List.of(poem.body().split("\n", -1));
        List<String> shown = design.getLines() == null ? lines
                : design.getLines().stream().filter(i -> i < lines.size()).map(lines::get).toList();
        Map<String, Object> sent = new LinkedHashMap<>();
        sent.put("kind", PoemKind.orPoem(poem.kind()).noun());
        sent.put("title", poem.title().isBlank() ? "(untitled)" : poem.title());
        sent.put("language", poem.language());
        sent.put("tags", poem.tags());
        sent.put("linesInTheImage", String.join("\n", shown));
        sent.put("shape", design.getFormat().name().toLowerCase() + " (" + RATIOS.get(design.getFormat()) + ")");
        if (idea != null) {
            sent.put("writersIdea", idea);
        }
        if (style != null) {
            sent.put("medium", style.medium());
        }
        var turn = gateway.respond(new AiCall(userId, null, AiPurpose.DESIGN_BACKGROUND, ModelTier.EVERYDAY),
                new AiRequest(instructions, List.of(new AiItem.UserMessage(json.writeValueAsString(sent))), List.of(),
                        3_000, schema),
                AiStreamListener.IGNORE);
        PromptReply reply;
        try {
            reply = json.readValue(turn.text(), PromptReply.class);
        } catch (JacksonException ex) {
            throw new AiUnavailableException("the background prompt wasn't valid JSON", ex);
        }
        if (reply.prompt() == null || reply.prompt().isBlank()) {
            throw new AiUnavailableException("the background prompt was empty", null);
        }
        return reply;
    }

    private String store(String userId, Design design, byte[] bytes, String contentType) {
        Document metadata = new Document("userId", userId)
                .append("designId", design.getId())
                .append("poemId", design.getPoemId())
                .append("contentType", contentType);
        ObjectId id = files.store(new ByteArrayInputStream(bytes), "background-" + design.getId(), contentType, metadata);
        return id.toHexString();
    }

    private GridFSFile file(String userId, String imageId) {
        if (!ObjectId.isValid(imageId)) {
            return null;
        }
        return files.findOne(Query.query(Criteria.where("_id").is(new ObjectId(imageId))
                .and("metadata.userId").is(userId)));
    }

    private void deleteFile(String imageId) {
        try {
            if (ObjectId.isValid(imageId)) {
                files.delete(Query.query(Criteria.where("_id").is(new ObjectId(imageId))));
            }
        } catch (RuntimeException ex) {
            log.warn("Could not delete background image {}", imageId, ex);
        }
    }

    private static String resource(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(path + " is missing", ex);
        }
    }
}
