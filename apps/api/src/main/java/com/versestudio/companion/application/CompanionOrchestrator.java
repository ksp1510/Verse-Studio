package com.versestudio.companion.application;

import com.versestudio.ai.application.AiCall;
import com.versestudio.ai.application.AiGateway;
import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.AiProperties;
import com.versestudio.ai.application.AiRequest;
import com.versestudio.ai.application.AiStreamListener;
import com.versestudio.ai.application.AiTurn;
import com.versestudio.ai.application.AiUsage;
import com.versestudio.ai.application.ModelTier;
import com.versestudio.ai.domain.AiPurpose;
import com.versestudio.common.error.DomainException;
import com.versestudio.companion.application.tools.ToolContext;
import com.versestudio.companion.application.tools.ToolRegistry;
import com.versestudio.companion.domain.Conversation;
import com.versestudio.companion.domain.ConversationMessage;
import com.versestudio.companion.domain.MessageRole;
import com.versestudio.companion.domain.Reference;
import com.versestudio.companion.domain.ToolUse;
import com.versestudio.companion.infrastructure.ConversationRepository;
import com.versestudio.companion.infrastructure.MessageRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * Runs one conversation turn (ADR 0005 §4): saves the writer's message, assembles the
 * context, lets the model look things up with the read-only tools (at most
 * {@value #MAX_ROUNDS} rounds), saves the reply with what it looked at, and titles a
 * new conversation. A failed turn keeps the writer's message, and sending it again
 * with the same {@code clientMessageId} retries it rather than adding another.
 */
@Service
public class CompanionOrchestrator {

    static final int MAX_ROUNDS = 6;
    static final String NO_ANSWER = "I couldn't put an answer together that time. Please try asking again.";
    static final String CUT_SHORT = "\n\n*(This reply was cut short.)*";

    private static final Logger log = LoggerFactory.getLogger(CompanionOrchestrator.class);
    private static final int TITLE_MAX = 80;

    /**
     * @param message the writer's text
     * @param clientMessageId the browser's id for this message (makes retries safe)
     */
    public record TurnRequest(String message, String clientMessageId, boolean thinkHarder) {
    }

    /** @param replayed the reply already existed (a retried send); nothing new was generated */
    public record TurnResult(Conversation conversation, ConversationMessage userMessage, ConversationMessage reply,
                             AiUsage usage, boolean replayed) {
    }

    private final ConversationService conversations;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messages;
    private final ContextAssembler assembler;
    private final ToolRegistry tools;
    private final ModelRouter router;
    private final AiGateway gateway;
    private final AiProperties properties;
    private final Clock clock;

    public CompanionOrchestrator(ConversationService conversations, ConversationRepository conversationRepository,
                                 MessageRepository messages, ContextAssembler assembler, ToolRegistry tools,
                                 ModelRouter router, AiGateway gateway, AiProperties properties, Clock clock) {
        this.conversations = conversations;
        this.conversationRepository = conversationRepository;
        this.messages = messages;
        this.assembler = assembler;
        this.tools = tools;
        this.router = router;
        this.gateway = gateway;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Checks a turn can start: the conversation is the writer's, the companion is on and
     * within budget. Call before streaming, so failures are ordinary JSON errors.
     */
    public Conversation checkCanStart(String userId, String conversationId) {
        Conversation conversation = conversations.get(userId, conversationId);
        conversations.checkEnabled(userId);
        gateway.checkAvailable(userId);
        return conversation;
    }

    public TurnResult turn(String userId, String writerName, String conversationId, TurnRequest request,
                           TurnListener listener) {
        Conversation conversation = checkCanStart(userId, conversationId);

        Optional<ConversationMessage> earlier = request.clientMessageId() == null ? Optional.empty()
                : messages.findByConversationIdAndClientMessageId(conversationId, request.clientMessageId());
        if (earlier.isPresent()) {
            Optional<ConversationMessage> answered = messages.findFirstByReplyTo(earlier.get().id());
            if (answered.isPresent()) {
                return new TurnResult(conversation, earlier.get(), answered.get(), AiUsage.NONE, true);
            }
        }
        ConversationMessage userMessage = earlier.orElseGet(() -> saveUserMessage(userId, conversationId, request));
        String message = userMessage.content(); // on a retry, what was first sent

        List<ConversationMessage> history = conversations.messages(conversationId, ConversationService.MESSAGES_SHOWN)
                .stream().filter(m -> !m.id().equals(userMessage.id())).toList();
        var assembled = assembler.assemble(userId, writerName, conversation.context(), history, message);
        ModelTier tier = router.tier(request.thinkHarder(), conversation.context(), message);

        List<AiItem> input = new ArrayList<>(assembled.input());
        Map<String, Reference> references = new LinkedHashMap<>();
        assembled.references().forEach(r -> references.put(key(r), r));
        List<ToolUse> toolUses = new ArrayList<>();
        StringBuilder reply = new StringBuilder();
        AiUsage usage = AiUsage.NONE;
        boolean truncated = false;

        for (int round = 1; round <= MAX_ROUNDS; round++) {
            boolean lastRound = round == MAX_ROUNDS;
            var modelRequest = new AiRequest(assembled.instructions(), input,
                    lastRound ? List.of() : tools.definitions(userId), properties.maxOutputTokens());
            AiTurn turn = gateway.respond(new AiCall(userId, conversationId, AiPurpose.CONVERSATION_TURN, tier),
                    modelRequest, separated(reply, listener));
            usage = usage.plus(turn.usage());
            truncated = turn.truncated();
            if (turn.toolCalls().isEmpty()) {
                break;
            }
            input.addAll(turn.output());
            for (AiItem.ToolCall call : turn.toolCalls()) {
                listener.onTool(tools.label(call));
                ToolRegistry.Ran ran = tools.run(new ToolContext(userId, conversationId), call);
                input.add(ran.result());
                toolUses.add(new ToolUse(call.name(), tools.recorded(call), ran.outcome().summary()));
                ran.outcome().references().forEach(r -> references.putIfAbsent(key(r), r));
            }
        }

        if (reply.toString().isBlank()) {
            reply.setLength(0);
            reply.append(NO_ANSWER);
            listener.onDelta(NO_ANSWER);
        } else if (truncated) {
            reply.append(CUT_SHORT);
            listener.onDelta(CUT_SHORT);
        }

        Instant now = Instant.now(clock);
        ConversationMessage saved = messages.save(new ConversationMessage(null, conversationId, userId,
                MessageRole.ASSISTANT, reply.toString(), List.copyOf(references.values()), toolUses,
                properties.model(tier).name(), null, userMessage.id(), now));
        Conversation updated = conversationRepository.findById(conversationId).orElse(conversation)
                .withMessages(1, now);
        if (updated.title() == null) {
            updated = updated.withTitle(title(userId, conversationId, message, saved.content()), now);
        }
        updated = conversationRepository.save(updated);
        return new TurnResult(updated, userMessage, saved, usage, false);
    }

    private ConversationMessage saveUserMessage(String userId, String conversationId, TurnRequest request) {
        Instant now = Instant.now(clock);
        try {
            ConversationMessage saved = messages.save(new ConversationMessage(null, conversationId, userId,
                    MessageRole.USER, request.message(), List.of(), List.of(), null, request.clientMessageId(), null,
                    now));
            conversationRepository.findById(conversationId)
                    .ifPresent(c -> conversationRepository.save(c.withMessages(1, now)));
            return saved;
        } catch (DuplicateKeyException ex) {
            // The same send raced in twice; use the first.
            return messages.findByConversationIdAndClientMessageId(conversationId, request.clientMessageId())
                    .orElseThrow(() -> ex);
        }
    }

    /** Streams the reply, putting a paragraph break between what the model said in different rounds. */
    private static AiStreamListener separated(StringBuilder reply, TurnListener listener) {
        boolean[] started = {false};
        return delta -> {
            if (!started[0]) {
                started[0] = true;
                if (!reply.isEmpty() && !delta.isEmpty()) {
                    reply.append("\n\n");
                    listener.onDelta("\n\n");
                }
            }
            reply.append(delta);
            listener.onDelta(delta);
        };
    }

    /** A short title made by the everyday model; the start of the message if that fails. */
    String title(String userId, String conversationId, String message, String answer) {
        String fallback = clip(message.strip().replaceAll("\\s+", " "), 60);
        try {
            AiTurn turn = gateway.respond(new AiCall(userId, conversationId, AiPurpose.CONVERSATION_TITLE,
                            ModelTier.EVERYDAY),
                    new AiRequest("Write a short title (2 to 6 words) for a conversation that begins with the"
                            + " exchange below, in the language of the writer's message. Reply with the title only:"
                            + " no quotes, no full stop.",
                            List.of(new AiItem.UserMessage("Writer: " + clip(message, 1500)
                                    + "\n\nCompanion: " + clip(answer, 1500))),
                            List.of(), 300),
                    AiStreamListener.IGNORE);
            String title = turn.text().strip().lines().findFirst().orElse("")
                    .replaceAll("^[\"'“”‘’*#\\s]+|[\"'“”‘’*.\\s]+$", "");
            return title.isBlank() ? fallback : clip(title, TITLE_MAX);
        } catch (DomainException ex) {
            log.debug("No title made: {}", ex.code());
            return fallback;
        }
    }

    private static String clip(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1).strip() + "…";
    }

    private static String key(Reference reference) {
        return reference.type() + ":" + reference.id();
    }
}
