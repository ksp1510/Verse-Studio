package com.versestudio.companion.api;

import com.versestudio.ai.application.AiGateway;
import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.common.api.PageResponse;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.companion.api.CompanionDtos.ConversationDetail;
import com.versestudio.companion.api.CompanionDtos.ConversationResponse;
import com.versestudio.companion.api.CompanionDtos.CreateConversationRequest;
import com.versestudio.companion.api.CompanionDtos.MessageResponse;
import com.versestudio.companion.api.CompanionDtos.SendMessageRequest;
import com.versestudio.companion.api.CompanionDtos.SettingsBody;
import com.versestudio.companion.api.CompanionDtos.SettingsResponse;
import com.versestudio.companion.api.CompanionDtos.TurnDone;
import com.versestudio.companion.api.CompanionDtos.UpdateConversationRequest;
import com.versestudio.companion.application.CompanionOrchestrator;
import com.versestudio.companion.application.CompanionOrchestrator.TurnRequest;
import com.versestudio.companion.application.ConversationService;
import com.versestudio.companion.application.TurnListener;
import com.versestudio.companion.domain.Conversation;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Conversations with the companion (ADR 0005 §3, §6). Sending a message answers with
 * Server-Sent Events: {@code delta} (reply text), {@code tool} (what it's looking up),
 * then {@code done} or {@code error}. Problems found before the reply starts (switched
 * off, budget spent, not found, invalid) are ordinary JSON errors instead.
 */
@RestController
@RequestMapping("/api/v1/companion")
public class CompanionController {

    private static final Logger log = LoggerFactory.getLogger(CompanionController.class);
    static final Duration STREAM_TIMEOUT = Duration.ofMinutes(5);

    private final ConversationService conversations;
    private final CompanionOrchestrator orchestrator;
    private final AiGateway gateway;
    private final ExecutorService turns = Executors.newVirtualThreadPerTaskExecutor();

    public CompanionController(ConversationService conversations, CompanionOrchestrator orchestrator,
                               AiGateway gateway) {
        this.conversations = conversations;
        this.orchestrator = orchestrator;
        this.gateway = gateway;
    }

    @PreDestroy
    void stop() {
        turns.close();
    }

    @GetMapping("/settings")
    public ApiResponse<SettingsResponse> settings(@AuthenticationPrincipal VerseUserPrincipal owner) {
        return ApiResponse.ok(new SettingsResponse(conversations.enabled(owner.id()), gateway.available(), gateway.imagesAvailable()));
    }

    @PutMapping("/settings")
    public ApiResponse<SettingsResponse> updateSettings(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                        @Valid @RequestBody SettingsBody body) {
        boolean enabled = conversations.setEnabled(owner.id(), body.enabled());
        return ApiResponse.ok(new SettingsResponse(enabled, gateway.available(), gateway.imagesAvailable()));
    }

    @PostMapping("/conversations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ConversationResponse> create(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                    @Valid @RequestBody(required = false) CreateConversationRequest body) {
        var context = body == null || body.context() == null ? null : body.context().toContext();
        return ApiResponse.ok(ConversationResponse.from(conversations.create(owner.id(), context)));
    }

    @GetMapping("/conversations")
    public ApiResponse<PageResponse<ConversationResponse>> list(
            @AuthenticationPrincipal VerseUserPrincipal owner,
            @RequestParam(required = false) String about,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(PageResponse.from(conversations.list(owner.id(), about, page, size),
                ConversationResponse::from));
    }

    @GetMapping("/conversations/{id}")
    public ApiResponse<ConversationDetail> get(@AuthenticationPrincipal VerseUserPrincipal owner,
                                               @PathVariable String id) {
        Conversation conversation = conversations.get(owner.id(), id);
        return ApiResponse.ok(new ConversationDetail(ConversationResponse.from(conversation),
                conversations.messages(conversation.id(), 200).stream().map(MessageResponse::from).toList()));
    }

    @PatchMapping("/conversations/{id}")
    public ApiResponse<ConversationResponse> update(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                    @PathVariable String id,
                                                    @Valid @RequestBody UpdateConversationRequest body) {
        var context = body.context() == null ? null : body.context().toContext();
        return ApiResponse.ok(ConversationResponse.from(conversations.update(owner.id(), id, body.title(), context)));
    }

    @DeleteMapping("/conversations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id) {
        conversations.delete(owner.id(), id);
    }

    @PostMapping(path = "/conversations/{id}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter send(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id,
                           @Valid @RequestBody SendMessageRequest body, HttpServletResponse response) {
        orchestrator.checkCanStart(owner.id(), id);
        // no-transform: proxies (the Next.js server's gzip among them) must pass each event on
        // at once rather than compressing, and so holding back, the whole reply.
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT.toMillis());
        Stream stream = new Stream(emitter);
        Map<String, String> mdc = MDC.getCopyOfContextMap();
        String userId = owner.id();
        String writer = owner.displayName();
        var request = new TurnRequest(body.message().strip(), body.clientMessageId(), Boolean.TRUE.equals(body.thinkHarder()));
        turns.submit(() -> {
            if (mdc != null) {
                MDC.setContextMap(mdc);
            }
            try {
                var result = orchestrator.turn(userId, writer, id, request, stream);
                stream.send("done", new TurnDone(ConversationResponse.from(result.conversation()),
                        MessageResponse.from(result.userMessage()), MessageResponse.from(result.reply()),
                        result.usage(), result.replayed()));
            } catch (DomainException ex) {
                stream.send("error", Map.of("code", ex.code(), "message", ex.getMessage()));
            } catch (RuntimeException ex) {
                log.error("Companion turn failed", ex);
                stream.send("error", Map.of("code", ErrorCode.INTERNAL_ERROR,
                        "message", "Something went wrong. Your message was kept; try again."));
            } finally {
                stream.complete();
                MDC.clear();
            }
        });
        return emitter;
    }

    /**
     * Sends events, ignoring a browser that has gone away: the turn carries on and the
     * reply is saved, so reopening the conversation shows it.
     */
    private static final class Stream implements TurnListener {

        private final SseEmitter emitter;
        private volatile boolean gone;

        Stream(SseEmitter emitter) {
            this.emitter = emitter;
            emitter.onError(error -> gone = true);
            emitter.onTimeout(() -> gone = true);
        }

        @Override
        public void onDelta(String text) {
            send("delta", Map.of("text", text));
        }

        @Override
        public void onTool(String label) {
            send("tool", Map.of("label", label));
        }

        synchronized void send(String event, Object data) {
            if (gone) {
                return;
            }
            try {
                emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException ex) {
                gone = true;
            }
        }

        void complete() {
            if (!gone) {
                emitter.complete();
            }
        }
    }
}
