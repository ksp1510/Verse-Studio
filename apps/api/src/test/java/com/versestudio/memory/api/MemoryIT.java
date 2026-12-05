package com.versestudio.memory.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.common.audit.AuditLog;
import com.versestudio.memory.application.MemoryService;
import com.versestudio.memory.domain.Memory;
import com.versestudio.memory.domain.MemoryKind;
import com.versestudio.memory.domain.MemorySource;
import com.versestudio.memory.domain.MemoryStatus;
import com.versestudio.memory.infrastructure.MemoryRepository;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The writer's memories: add, edit, suggestions, the switch, limits and forgetting (ADR 0006 §2, §3). */
class MemoryIT extends IntegrationTest {

    @Autowired
    private MemoryService service;
    @Autowired
    private MemoryRepository repository;
    @Autowired
    private MongoTemplate mongo;

    private Session owner;
    private String userId;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.8." + (int) (Math.random() * 200 + 1));
        perform(delete("/api/v1/memory/memories?confirm=FORGET_EVERYTHING")).andExpect(status().isNoContent());
        userId = JsonPath.read(perform(get("/api/v1/auth/me")).andReturn().getResponse().getContentAsString(),
                "$.data.id");
    }

    @AfterEach
    void memoryBackOn() throws Exception {
        perform(put("/api/v1/memory/settings").content("{\"memoryEnabled\":true}"));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String add(String kind, String text) throws Exception {
        return json(perform(post("/api/v1/memory/memories").content("""
                {"kind":"%s","text":"%s"}""".formatted(kind, text))).andExpect(status().isCreated()))
                .read("$.data.id");
    }

    @Test
    void addsEditsListsAndDeletesMemories() throws Exception {
        String id = add("PREFERENCE", "  Wants blunt   feedback on line breaks ");
        add("PROJECT", "A monsoon chapbook for spring");

        perform(get("/api/v1/memory/memories"))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[1].text").value("Wants blunt feedback on line breaks"))
                .andExpect(jsonPath("$.data[1].source").value("WRITER"))
                .andExpect(jsonPath("$.data[1].status").value("ACTIVE"));

        perform(patch("/api/v1/memory/memories/" + id).content("{\"kind\":\"STYLE\",\"text\":\"Short lines\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("STYLE"))
                .andExpect(jsonPath("$.data.text").value("Short lines"));
        perform(get("/api/v1/memory/status"))
                .andExpect(jsonPath("$.data.memoryEnabled").value(true))
                .andExpect(jsonPath("$.data.remembered").value(2))
                .andExpect(jsonPath("$.data.limit").value(200));

        perform(delete("/api/v1/memory/memories/" + id)).andExpect(status().isNoContent());
        perform(get("/api/v1/memory/memories")).andExpect(jsonPath("$.data.length()").value(1));
        perform(delete("/api/v1/memory/memories/" + id)).andExpect(status().isNotFound());

        // The audit log never holds the text.
        List<AuditLog> entries = mongo.findAll(AuditLog.class).stream()
                .filter(e -> id.equals(e.resourceId())).toList();
        assertThat(entries).extracting(AuditLog::action).contains("memory.added", "memory.edited", "memory.deleted");
        assertThat(entries.toString()).doesNotContain("blunt").doesNotContain("Short lines");
    }

    @Test
    void rejectsEmptyOrTooLongText() throws Exception {
        perform(post("/api/v1/memory/memories").content("{\"kind\":\"STYLE\",\"text\":\"   \"}"))
                .andExpect(status().isBadRequest());
        perform(post("/api/v1/memory/memories").content("{\"kind\":\"STYLE\",\"text\":\"" + "a".repeat(301) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        perform(post("/api/v1/memory/memories").content("{\"kind\":\"MOOD\",\"text\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void suggestionsWaitForTheWriterAndDismissedOnesAreNotSuggestedAgain() throws Exception {
        var first = service.suggest(userId, "conv-1", MemoryKind.PROJECT, "Working on a monsoon chapbook.");
        var second = service.suggest(userId, "conv-1", MemoryKind.PREFERENCE, "Prefers free verse");
        assertThat(first.memory()).isPresent();

        // Suggestions aren't memories until accepted.
        perform(get("/api/v1/memory/memories")).andExpect(jsonPath("$.data.length()").value(0));
        perform(get("/api/v1/memory/memories?status=SUGGESTED&conversationId=conv-1"))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].source").value("COMPANION"));
        assertThat(service.forCompanion(userId)).isEmpty();

        perform(patch("/api/v1/memory/memories/" + first.memory().get().id())
                .content("{\"accept\":true,\"text\":\"Working on a monsoon chapbook for spring\"}"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        perform(delete("/api/v1/memory/memories/" + second.memory().get().id())).andExpect(status().isNoContent());

        assertThat(service.forCompanion(userId)).extracting(Memory::text)
                .containsExactly("Working on a monsoon chapbook for spring");
        perform(get("/api/v1/memory/memories?status=SUGGESTED")).andExpect(jsonPath("$.data.length()").value(0));
        perform(get("/api/v1/memory/memories?status=DISMISSED")).andExpect(jsonPath("$.data.length()").value(0));
        perform(delete("/api/v1/memory/memories/" + second.memory().get().id())).andExpect(status().isNotFound());

        // Not again: declined, already remembered (case and full stop ignored), or already waiting.
        assertThat(service.suggest(userId, "conv-2", MemoryKind.PREFERENCE, "prefers FREE verse.").reason())
                .contains("declined");
        assertThat(service.suggest(userId, "conv-2", MemoryKind.PROJECT, "working on a monsoon chapbook for spring")
                .reason()).contains("already remembered");
        service.suggest(userId, "conv-2", MemoryKind.STYLE, "Writes ghazals");
        assertThat(service.suggest(userId, "conv-3", MemoryKind.STYLE, "Writes ghazals").reason())
                .contains("already suggested");
    }

    @Test
    void limitsSuggestionsPerConversation() {
        IntStream.range(0, MemoryService.SUGGESTIONS_PER_CONVERSATION)
                .forEach(i -> assertThat(service.suggest(userId, "busy", MemoryKind.STYLE, "Idea " + i).memory())
                        .isPresent());
        assertThat(service.suggest(userId, "busy", MemoryKind.STYLE, "One more").memory()).isEmpty();
        assertThat(service.suggest(userId, "quiet", MemoryKind.STYLE, "One more").memory()).isPresent();
    }

    @Test
    void switchedOffMemoriesAreKeptButNotUsedOrSuggested() throws Exception {
        add("ABOUT_ME", "Writes in Gujarati and English");
        perform(put("/api/v1/memory/settings").content("{\"memoryEnabled\":false}"))
                .andExpect(jsonPath("$.data.memoryEnabled").value(false));

        assertThat(service.forCompanion(userId)).isEmpty();
        assertThat(service.suggest(userId, "c", MemoryKind.STYLE, "Loves rain").reason()).contains("switched memory off");
        perform(get("/api/v1/memory/memories")).andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void stopsAtTheLimit() throws Exception {
        Instant now = Instant.now();
        repository.saveAll(IntStream.range(0, MemoryService.LIMIT).mapToObj(i -> new Memory(null, userId,
                MemoryKind.STYLE, "Memory " + i, MemoryStatus.ACTIVE, MemorySource.WRITER, null, now, now)).toList());
        perform(post("/api/v1/memory/memories").content("{\"kind\":\"STYLE\",\"text\":\"One too many\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEMORY_LIMIT_REACHED"));
        String waiting = service.suggest(userId, "c", MemoryKind.STYLE, "Waiting").memory().orElseThrow().id();
        perform(patch("/api/v1/memory/memories/" + waiting).content("{\"accept\":true}"))
                .andExpect(status().isConflict());
    }

    @Test
    void forgetsEverythingOnlyWhenConfirmed() throws Exception {
        add("STYLE", "Short lines");
        service.suggest(userId, "c", MemoryKind.STYLE, "Rain");
        perform(delete("/api/v1/memory/memories")).andExpect(status().isBadRequest());
        perform(get("/api/v1/memory/memories")).andExpect(jsonPath("$.data.length()").value(1));

        perform(delete("/api/v1/memory/memories?confirm=FORGET_EVERYTHING")).andExpect(status().isNoContent());
        assertThat(repository.findByUserId(userId)).isEmpty();
    }

    @Test
    void exportsMemoriesAsAFile() throws Exception {
        add("PROJECT", "A monsoon chapbook");
        service.suggest(userId, "c", MemoryKind.STYLE, "Rain on tin roofs");
        var response = perform(get("/api/v1/memory/memories/export"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString(
                        "verse-studio-memories.json")));
        DocumentContext file = json(response);
        assertThat((String) file.read("$.format")).isEqualTo("verse-studio-memories");
        assertThat((String) file.read("$.remembered[0].text")).isEqualTo("A monsoon chapbook");
        assertThat((String) file.read("$.suggested[0].text")).isEqualTo("Rain on tin roofs");
    }

    @Test
    void memoriesAreOnlyTheirOwners() throws Exception {
        Instant now = Instant.now();
        Memory someoneElses = repository.save(new Memory(null, "another-user", MemoryKind.STYLE, "Not yours",
                MemoryStatus.ACTIVE, MemorySource.WRITER, null, now, now));
        perform(patch("/api/v1/memory/memories/" + someoneElses.id()).content("{\"text\":\"Mine now\"}"))
                .andExpect(status().isNotFound());
        perform(delete("/api/v1/memory/memories/" + someoneElses.id())).andExpect(status().isNotFound());
        perform(get("/api/v1/memory/memories")).andExpect(jsonPath("$.data.length()").value(0));
        repository.delete(someoneElses);
    }

    @Test
    void needsSigningIn() throws Exception {
        mvc.perform(get("/api/v1/memory/memories")).andExpect(status().isUnauthorized());
    }
}
