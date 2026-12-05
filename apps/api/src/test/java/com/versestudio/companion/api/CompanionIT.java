package com.versestudio.companion.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.FakeAiProvider;
import com.versestudio.ai.application.AiTool;
import com.versestudio.ai.application.ModelTier;
import com.versestudio.companion.infrastructure.MessageRepository;
import com.versestudio.memory.application.MemoryService;
import com.versestudio.memory.domain.MemoryKind;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Conversations, streamed turns, tools and the companion's privacy rules (ADR 0005). */
class CompanionIT extends IntegrationTest {

    @Autowired
    private FakeAiProvider ai;
    @Autowired
    private MemoryService memories;
    @Autowired
    private MessageRepository messageRepository;

    private Session owner;
    /** A word no other test uses, so searches find only this test's poems. */
    private String word;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.7." + (int) (Math.random() * 200 + 1));
        ai.reset();
        word = "zq" + UUID.randomUUID().toString().substring(0, 8);
    }

    @AfterEach
    void companionBackOn() throws Exception {
        perform(put("/api/v1/companion/settings").content("{\"enabled\":true}"));
        perform(put("/api/v1/memory/settings").content("{\"memoryEnabled\":true}"));
    }

    private String userId() throws Exception {
        return json(perform(get("/api/v1/auth/me"))).read("$.data.id");
    }

    private static List<String> toolNames(FakeAiProvider.Received received) {
        return received.request().tools().stream().map(AiTool::name).toList();
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String poem(String title, String body, boolean aiExcluded) throws Exception {
        return json(perform(post("/api/v1/poems").content("""
                {"title":"%s","body":"%s","language":"en","aiExcluded":%s}
                """.formatted(title, body, aiExcluded))).andExpect(status().isCreated())).read("$.data.id");
    }

    private String conversation(String contextJson) throws Exception {
        return json(perform(post("/api/v1/companion/conversations")
                .content(contextJson == null ? "{}" : "{\"context\":" + contextJson + "}"))
                .andExpect(status().isCreated())).read("$.data.id");
    }

    private org.springframework.mock.web.MockHttpServletResponse lastResponse;

    private record Event(String name, DocumentContext data) {
    }

    /** Sends a message and waits for the stream to finish. */
    private List<Event> send(String conversationId, String message, String clientMessageId) throws Exception {
        String body = clientMessageId == null
                ? "{\"message\":\"%s\"}".formatted(message)
                : "{\"message\":\"%s\",\"clientMessageId\":\"%s\"}".formatted(message, clientMessageId);
        MvcResult result = perform(post("/api/v1/companion/conversations/" + conversationId + "/messages")
                .content(body)).andReturn();
        if (!result.getRequest().isAsyncStarted()) {
            throw new AssertionError("Not streamed: " + result.getResponse().getStatus() + " "
                    + result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        }
        lastResponse = result.getResponse();
        long deadline = System.currentTimeMillis() + 10_000;
        String text;
        do {
            text = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            // The last event is complete only once its blank line has arrived: the server may
            // write an event's name and its data separately.
            boolean finished = text.contains("event:done") || text.contains("event:error");
            if (finished && text.endsWith("\n\n")) {
                break;
            }
            Thread.sleep(20);
        } while (System.currentTimeMillis() < deadline);
        List<Event> events = new ArrayList<>();
        for (String block : text.split("\n\n")) {
            String name = null;
            StringBuilder data = new StringBuilder();
            for (String line : block.split("\n")) {
                if (line.startsWith("event:")) {
                    name = line.substring(6);
                } else if (line.startsWith("data:")) {
                    data.append(line.substring(5));
                }
            }
            if (name != null) {
                events.add(new Event(name, JsonPath.parse(data.toString())));
            }
        }
        return events;
    }

    private static Event last(List<Event> events) {
        return events.getLast();
    }

    /**
     * Everything the server sent the provider, as one string, to prove what never left it.
     * The model's own tool calls (echoed back to it) are left out: they are its words, not ours.
     */
    private String everythingSent() {
        StringBuilder all = new StringBuilder();
        for (var received : ai.received()) {
            all.append(received.request().instructions()).append('\n');
            for (AiItem item : received.request().input()) {
                if (!(item instanceof AiItem.ToolCall)) {
                    all.append(item).append('\n');
                }
            }
        }
        return all.toString();
    }

    @Test
    void needsSigningIn() throws Exception {
        mvc.perform(get("/api/v1/companion/conversations")).andExpect(status().isUnauthorized());
    }

    @Test
    void answersFromTheLibraryWithToolsAndStreamsTheReply() throws Exception {
        String monsoon = poem("Monsoon " + word, "rain " + word + " on the tin roof", false);
        String id = conversation(null);
        ai.callTools(new AiItem.ToolCall("c1", "search_poems", "{\"query\":\"" + word + "\"}"))
                .reply("You have one: Monsoon.")
                .reply("\"Poems about rain.\"");

        List<Event> events = send(id, "Which poems mention " + word + "?", null);

        assertThat(events).extracting(Event::name).startsWith("tool").contains("delta").endsWith("done");
        assertThat(lastResponse.getHeader("Cache-Control")).as("proxies must not buffer the stream")
                .isEqualTo("no-cache, no-transform");
        assertThat(events.getFirst().data().read("$.label", String.class)).contains(word);
        String streamed = events.stream().filter(e -> e.name().equals("delta"))
                .map(e -> e.data().read("$.text", String.class)).reduce("", String::concat);
        assertThat(streamed).isEqualTo("You have one: Monsoon.");
        DocumentContext done = last(events).data();
        assertThat(done.read("$.reply.content", String.class)).isEqualTo("You have one: Monsoon.");
        assertThat(done.read("$.reply.references[0].id", String.class)).isEqualTo(monsoon);
        assertThat(done.read("$.reply.toolUses[0].summary", String.class)).isEqualTo("1 poem");
        assertThat(done.read("$.conversation.title", String.class)).isEqualTo("Poems about rain");
        assertThat(done.read("$.usage.inputTokens", Integer.class)).isPositive();

        // The tool's answer reached the model, and the everyday model was used.
        var second = ai.received().get(1);
        assertThat(second.request().input()).anySatisfy(item -> assertThat(item).isInstanceOfSatisfying(
                AiItem.ToolResult.class, r -> assertThat(r.output()).contains(monsoon, "rain " + word)));
        assertThat(second.model().name()).isEqualTo("gpt-6.1-terra");

        perform(get("/api/v1/companion/conversations/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.conversation.title").value("Poems about rain"))
                .andExpect(jsonPath("$.data.conversation.messageCount").value(2))
                .andExpect(jsonPath("$.data.messages[0].role").value("USER"))
                .andExpect(jsonPath("$.data.messages[1].role").value("ASSISTANT"))
                .andExpect(jsonPath("$.data.messages[1].references[0].title").value("Monsoon " + word));
    }

    @Test
    void aPoemKeptAwayNeverReachesTheProvider() throws Exception {
        String secret = poem("Secret " + word, "hidden " + word + " line", true);
        String visible = poem("Open " + word, "open " + word + " line", false);
        String collection = json(perform(post("/api/v1/collections").content("{\"title\":\"Book " + word + "\"}"))
                .andExpect(status().isCreated())).read("$.data.id");
        perform(put("/api/v1/collections/" + collection + "/poems/" + secret))
                .andExpect(status().isOk());
        perform(put("/api/v1/collections/" + collection + "/poems/" + visible))
                .andExpect(status().isOk());

        // Opened from the private poem, the model is asked about it and tries every way in.
        String id = conversation("{\"type\":\"POEM\",\"referenceId\":\"" + secret + "\"}");
        ai.callTools(
                        new AiItem.ToolCall("c1", "search_poems", "{\"query\":\"" + word + "\"}"),
                        new AiItem.ToolCall("c2", "get_poem", "{\"id\":\"" + secret + "\"}"),
                        new AiItem.ToolCall("c3", "get_collection", "{\"id\":\"" + collection + "\"}"),
                        new AiItem.ToolCall("c4", "recent_poems", "{}"),
                        new AiItem.ToolCall("c5", "search_poems", "{\"collection_id\":\"" + collection + "\"}"),
                        new AiItem.ToolCall("c6", "library_overview", "{}"))
                .reply("I can't see that one.")
                .reply("Private poem");

        List<Event> events = send(id, "What does this poem say?", null);
        assertThat(last(events).name()).isEqualTo("done");

        String sent = everythingSent();
        assertThat(sent).doesNotContain("hidden " + word, "Secret " + word, secret);
        assertThat(sent).contains("open " + word, "(private poem)", "can't see");
        assertThat(last(events).data().read("$.reply.references[*].id", List.class)).doesNotContain(secret);
    }

    @Test
    void aCollectionConversationIncludesItsStructureAndReviewsUseTheDeepModel() throws Exception {
        String poem = poem("Dawn " + word, "first light", false);
        String collection = json(perform(post("/api/v1/collections").content("{\"title\":\"Dawn Book\"}"))
                .andExpect(status().isCreated())).read("$.data.id");
        perform(put("/api/v1/collections/" + collection + "/poems/" + poem))
                .andExpect(status().isOk());
        String id = conversation("{\"type\":\"COLLECTION\",\"referenceId\":\"" + collection + "\"}");
        ai.reply("It opens at dawn.").reply("Dawn review");

        DocumentContext done = last(send(id, "Please review this", null)).data();

        var first = ai.received().getFirst();
        assertThat(first.request().instructions()).contains("Dawn Book", "Dawn " + word);
        assertThat(first.model().name()).isEqualTo("gpt-6.2-sol");
        assertThat(done.read("$.reply.references[0].id", String.class)).isEqualTo(collection);
        assertThat(ModelTier.DEEP).isNotNull();
    }

    @Test
    void aRetriedSendNeverAnswersTwice() throws Exception {
        String id = conversation(null);
        String clientId = UUID.randomUUID().toString();
        ai.reply("Hello.").reply("Greeting");

        send(id, "Hello", clientId);
        List<Event> again = send(id, "Hello", clientId);

        assertThat(last(again).name()).isEqualTo("done");
        assertThat(last(again).data().read("$.replayed", Boolean.class)).isTrue();
        assertThat(last(again).data().read("$.reply.content", String.class)).isEqualTo("Hello.");
        assertThat(ai.received()).hasSize(2); // one reply and one title, not two of each
        perform(get("/api/v1/companion/conversations/" + id))
                .andExpect(jsonPath("$.data.messages.length()").value(2));
    }

    @Test
    void aFailedTurnKeepsTheMessageAndCanBeRetried() throws Exception {
        String id = conversation(null);
        String clientId = UUID.randomUUID().toString();
        ai.fail();

        Event failed = last(send(id, "Are you there?", clientId));
        assertThat(failed.name()).isEqualTo("error");
        assertThat(failed.data().read("$.code", String.class)).isEqualTo("AI_UNAVAILABLE");
        assertThat(failed.data().read("$.message", String.class)).contains("Your work is safe");
        perform(get("/api/v1/companion/conversations/" + id))
                .andExpect(jsonPath("$.data.messages.length()").value(1))
                .andExpect(jsonPath("$.data.messages[0].content").value("Are you there?"));

        ai.reply("Yes.").reply("Checking in");
        assertThat(last(send(id, "Are you there?", clientId)).name()).isEqualTo("done");
        perform(get("/api/v1/companion/conversations/" + id))
                .andExpect(jsonPath("$.data.messages.length()").value(2))
                .andExpect(jsonPath("$.data.conversation.messageCount").value(2));
    }

    @Test
    void stopsLookingThingsUpAfterSixRoundsAndAnswers() throws Exception {
        String id = conversation(null);
        for (int i = 0; i < 5; i++) {
            ai.callTools(new AiItem.ToolCall("c" + i, "recent_poems", "{}"));
        }
        ai.reply("Here is what I found.").reply("Rounds");

        DocumentContext done = last(send(id, "Keep looking", null)).data();

        assertThat(done.read("$.reply.content", String.class)).isEqualTo("Here is what I found.");
        assertThat(ai.received().get(4).request().tools()).isNotEmpty();
        assertThat(ai.received().get(5).request().tools()).as("last round: answer, no more tools").isEmpty();
        assertThat(done.read("$.reply.toolUses.length()", Integer.class)).isEqualTo(5);
    }

    @Test
    void aBadToolCallIsReportedToTheModelNotTheWriter() throws Exception {
        String id = conversation(null);
        ai.callTools(new AiItem.ToolCall("c1", "get_poem", "{}"), new AiItem.ToolCall("c2", "delete_poem", "{}"),
                        new AiItem.ToolCall("c3", "search_poems", "not json"))
                .reply("Sorry, let me try again later.").reply("Oops");

        assertThat(last(send(id, "Hi", null)).name()).isEqualTo("done");
        var results = ai.received().get(1).request().input().stream()
                .filter(AiItem.ToolResult.class::isInstance).map(r -> ((AiItem.ToolResult) r).output()).toList();
        assertThat(results).containsExactly("{\"error\":\"'id' is required.\"}",
                "{\"error\":\"There is no tool called 'delete_poem'.\"}",
                "{\"error\":\"The arguments must be a JSON object.\"}");
    }

    @Test
    void earlierMessagesAreSentAsHistory() throws Exception {
        String id = conversation(null);
        ai.reply("First answer.").reply("Chat");
        send(id, "First question", null);
        ai.reset();
        ai.reply("Second answer.");

        send(id, "Second question", null);

        assertThat(ai.received().getFirst().request().input()).containsExactly(
                new AiItem.UserMessage("First question"),
                new AiItem.AssistantMessage("First answer."),
                new AiItem.UserMessage("Second question"));
    }

    @Test
    void switchedOffNothingIsSent() throws Exception {
        perform(get("/api/v1/companion/settings")).andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.available").value(true));
        perform(put("/api/v1/companion/settings").content("{\"enabled\":false}"))
                .andExpect(jsonPath("$.data.enabled").value(false));
        String id = conversation(null);

        perform(post("/api/v1/companion/conversations/" + id + "/messages").content("{\"message\":\"Hi\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AI_DISABLED"));
        assertThat(ai.received()).isEmpty();
    }

    @Test
    void conversationsCanBeListedRenamedAndDeleted() throws Exception {
        String poem = poem("Context " + word, "x", false);
        String id = conversation("{\"type\":\"POEM\",\"referenceId\":\"" + poem + "\"}");

        String other = conversation(null);
        perform(get("/api/v1/companion/conversations")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(other))
                .andExpect(jsonPath("$.data.items[1].context.type").value("POEM"));
        // Only the conversations about one poem (the editor's companion panel).
        perform(get("/api/v1/companion/conversations?about=" + poem)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalItems").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(id));
        perform(patch("/api/v1/companion/conversations/" + id).content("{\"title\":\"  Mine \"}"))
                .andExpect(jsonPath("$.data.title").value("Mine"))
                .andExpect(jsonPath("$.data.context.referenceId").value(poem));
        perform(patch("/api/v1/companion/conversations/" + id).content("{\"context\":{\"type\":\"NONE\"}}"))
                .andExpect(jsonPath("$.data.context.type").value("NONE"))
                .andExpect(jsonPath("$.data.title").value("Mine"));

        ai.reply("Hi.");
        send(id, "Hello", null);
        perform(delete("/api/v1/companion/conversations/" + id)).andExpect(status().isNoContent());
        perform(get("/api/v1/companion/conversations/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void contextMustBeTheWritersOwn() throws Exception {
        perform(post("/api/v1/companion/conversations")
                .content("{\"context\":{\"type\":\"POEM\",\"referenceId\":\"nope\"}}"))
                .andExpect(status().isNotFound());
        perform(post("/api/v1/companion/conversations/unknown/messages").content("{\"message\":\"Hi\"}"))
                .andExpect(status().isNotFound());
        String id = conversation(null);
        perform(post("/api/v1/companion/conversations/" + id + "/messages").content("{\"message\":\" \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void keepingAPoemAwayIsAnEditableSyncedField() throws Exception {
        String id = poem("Flag " + word, "x", false);
        DocumentContext poem = json(perform(get("/api/v1/poems/" + id)));
        assertThat(poem.read("$.data.aiExcluded", Boolean.class)).isFalse();

        perform(put("/api/v1/poems/" + id).content("""
                {"title":"Flag","body":"x","status":"DRAFT","tags":[],"expectedRevision":%d,"aiExcluded":true}
                """.formatted(poem.read("$.data.revision", Long.class))))
                .andExpect(jsonPath("$.data.aiExcluded").value(true));
        long revision = json(perform(get("/api/v1/poems/" + id))).read("$.data.revision", Long.class);
        // An older client that doesn't send the field leaves it as it is.
        perform(put("/api/v1/poems/" + id).content("""
                {"title":"Flag 2","body":"x","status":"DRAFT","tags":[],"expectedRevision":%d}
                """.formatted(revision)))
                .andExpect(jsonPath("$.data.aiExcluded").value(true));
        perform(get("/api/v1/sync/changes")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.poems[?(@.id == '" + id + "')].aiExcluded").value(true));
    }

    @Test
    void rememberedMemoriesShapeEveryConversationWhileMemoryIsOn() throws Exception {
        perform(delete("/api/v1/memory/memories?confirm=FORGET_EVERYTHING"));
        perform(post("/api/v1/memory/memories")
                .content("{\"kind\":\"PREFERENCE\",\"text\":\"Wants blunt feedback " + word + "\"}"))
                .andExpect(status().isCreated());
        memories.suggest(userId(), "elsewhere", MemoryKind.STYLE, "Pending " + word);
        String id = conversation(null);

        ai.reply("Noted.").reply("Feedback");
        send(id, "How should you talk to me?", null);
        var turn = ai.received().getFirst();
        assertThat(turn.request().instructions())
                .contains("# What the writer has asked you to remember")
                .contains("- [Preferences] Wants blunt feedback " + word)
                .doesNotContain("Pending " + word);
        assertThat(toolNames(turn)).contains("suggest_memory");

        // Switched off: kept, but neither sent nor suggested.
        perform(put("/api/v1/memory/settings").content("{\"memoryEnabled\":false}")).andExpect(status().isOk());
        ai.reset();
        ai.reply("Fine.");
        send(id, "And now?", null);
        var off = ai.received().getFirst();
        assertThat(off.request().instructions()).doesNotContain("blunt feedback").doesNotContain("# What the writer has asked you to remember");
        assertThat(toolNames(off)).doesNotContain("suggest_memory").contains("search_poems");
    }

    @Test
    void suggestsAMemoryThatWaitsForTheWriter() throws Exception {
        perform(delete("/api/v1/memory/memories?confirm=FORGET_EVERYTHING"));
        String id = conversation(null);
        String call = "{\"kind\":\"PROJECT\",\"text\":\"Working on a monsoon chapbook " + word + "\"}";
        ai.callTools(new AiItem.ToolCall("m1", "suggest_memory", call))
                .reply("I've suggested remembering your chapbook.")
                .reply("Chapbook");

        DocumentContext done = last(send(id, "I'm putting together a monsoon chapbook.", null)).data();

        assertThat(done.read("$.reply.toolUses[0].name", String.class)).isEqualTo("suggest_memory");
        assertThat(done.read("$.reply.toolUses[0].summary", String.class)).isEqualTo("suggested a memory");
        assertThat(ai.received().get(1).request().input()).anySatisfy(item -> assertThat(item)
                .isInstanceOfSatisfying(AiItem.ToolResult.class, r -> assertThat(r.output()).contains("\"suggested\":true")));
        perform(get("/api/v1/memory/memories?status=SUGGESTED&conversationId=" + id))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].text").value("Working on a monsoon chapbook " + word))
                .andExpect(jsonPath("$.data[0].kind").value("PROJECT"));
        // Not remembered yet, and the conversation's record keeps the kind, not the words.
        perform(get("/api/v1/memory/memories")).andExpect(jsonPath("$.data.length()").value(0));
        String reply = done.read("$.reply.id", String.class);
        assertThat(messageRepository.findById(reply).orElseThrow().toolUses().getFirst().arguments())
                .isEqualTo("{\"kind\":\"PROJECT\"}");

        // The same again is refused, with the reason for the model.
        ai.reset();
        ai.callTools(new AiItem.ToolCall("m2", "suggest_memory", call)).reply("It's already waiting for you.");
        send(id, "Remember my chapbook.", null);
        assertThat(ai.received().get(1).request().input()).anySatisfy(item -> assertThat(item)
                .isInstanceOfSatisfying(AiItem.ToolResult.class, r -> assertThat(r.output()).contains("already suggested")));
    }

    @Test
    void cannotSuggestWhileMemoryIsOff() throws Exception {
        perform(put("/api/v1/memory/settings").content("{\"memoryEnabled\":false}"));
        String id = conversation(null);
        ai.callTools(new AiItem.ToolCall("m1", "suggest_memory", "{\"kind\":\"STYLE\",\"text\":\"Rain " + word + "\"}"))
                .reply("I can't.").reply("Rain");
        send(id, "Remember that I love rain.", null);
        assertThat(ai.received().get(1).request().input()).anySatisfy(item -> assertThat(item)
                .isInstanceOfSatisfying(AiItem.ToolResult.class, r -> assertThat(r.output()).contains("no tool called")));
        perform(get("/api/v1/memory/memories?status=SUGGESTED&conversationId=" + id))
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void findsPoemsByMeaningWithoutEverReachingAPrivateOne() throws Exception {
        String rain = poem("Monsoon " + word, "rain " + word + " gutter tin roof night", false);
        String secret = poem("Secret " + word, "rain " + word + " gutter tin roof night", true);
        String id = conversation(null);
        ai.callTools(new AiItem.ToolCall("s1", "find_poems_by_meaning", "{\"about\":\"rain " + word + " on a roof\"}"),
                        new AiItem.ToolCall("s2", "similar_poems", "{\"poem_id\":\"" + rain + "\"}"),
                        new AiItem.ToolCall("s3", "similar_poems", "{\"poem_id\":\"" + secret + "\"}"))
                .reply("Monsoon is about rain.")
                .reply("Rain poems");

        DocumentContext done = last(send(id, "Which poems are about rain on a roof?", null)).data();

        assertThat(toolNames(ai.received().getFirst())).contains("find_poems_by_meaning", "similar_poems");
        assertThat(done.read("$.reply.references[0].id", String.class)).isEqualTo(rain);
        List<AiItem.ToolResult> results = ai.received().get(1).request().input().stream()
                .filter(AiItem.ToolResult.class::isInstance).map(AiItem.ToolResult.class::cast).toList();
        assertThat(results.get(0).output()).contains(rain, "\"match\":\"strong\"");
        assertThat(results.get(2).output()).contains("No poem with that id");
        assertThat(everythingSent()).doesNotContain(secret);
    }
}
