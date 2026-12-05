package com.versestudio.literary.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.FakeAiProvider;
import com.versestudio.companion.infrastructure.MessageRepository;
import com.versestudio.literary.domain.Proposal;
import com.versestudio.literary.infrastructure.ProposalRepository;
import com.versestudio.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** The companion proposes revisions and new poems; the writer applies them (ADR 0007 §4). */
class ProposalIT extends IntegrationTest {

    private static final String ORIGINAL = "The rain writes letters\non the tin roof all night,\nand no one answers.";
    private static final String REVISED = "The rain writes letters\non the tin roof all night;\nno one answers.";

    @Autowired
    private FakeAiProvider ai;
    @Autowired
    private ProposalRepository proposalRepository;
    @Autowired
    private MessageRepository messageRepository;
    @Autowired
    private JsonMapper mapper;

    private Session owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = signIn("10.0.12." + (int) (Math.random() * 200 + 1));
        ai.reset();
    }

    @AfterEach
    void companionBackOn() throws Exception {
        perform(put("/api/v1/companion/settings").content("{\"enabled\":true}"));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(owner.apply(request));
    }

    private DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String poem(boolean aiExcluded) throws Exception {
        return json(perform(post("/api/v1/poems").content(mapper.writeValueAsString(Map.of(
                "title", "Monsoon", "body", ORIGINAL, "language", "en", "aiExcluded", aiExcluded))))
                .andExpect(status().isCreated())).read("$.data.id");
    }

    private DocumentContext poemNow(String id) throws Exception {
        return json(perform(get("/api/v1/poems/" + id)).andExpect(status().isOk()));
    }

    private String conversation() throws Exception {
        return json(perform(post("/api/v1/companion/conversations").content("{}"))
                .andExpect(status().isCreated())).read("$.data.id");
    }

    private String args(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return mapper.writeValueAsString(map);
    }

    /** One turn in which the model calls one tool, then replies; returns the tool's result as the model saw it. */
    private String turn(String conversationId, String tool, String arguments) throws Exception {
        ai.reset();
        ai.callTools(new AiItem.ToolCall("t1", tool, arguments)).reply("I've proposed it below.").reply("Title");
        MvcResult result = perform(post("/api/v1/companion/conversations/" + conversationId + "/messages")
                .content("{\"message\":\"Please tighten it\"}")).andReturn();
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            String text = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            if ((text.contains("event:done") || text.contains("event:error")) && text.endsWith("\n\n")) {
                break;
            }
            Thread.sleep(20);
        }
        return ai.received().get(1).request().input().stream()
                .filter(AiItem.ToolResult.class::isInstance).map(r -> ((AiItem.ToolResult) r).output())
                .findFirst().orElseThrow();
    }

    private DocumentContext proposals(String conversationId) throws Exception {
        return json(perform(get("/api/v1/literary/proposals?conversationId=" + conversationId)).andExpect(status().isOk()));
    }

    @Test
    void aRevisionWaitsForTheWriterAndApplyingItKeepsTheOldText() throws Exception {
        String poemId = poem(false);
        String id = conversation();
        String result = turn(id, "propose_revision", args("poem_id", poemId, "body", REVISED, "note", "Cut a word."));
        assertThat(result).contains("\"proposed\":true");

        // Proposed, not applied: the poem is unchanged.
        DocumentContext listed = proposals(id);
        assertThat(listed.read("$.data.length()", Integer.class)).isEqualTo(1);
        assertThat(listed.read("$.data[0].kind", String.class)).isEqualTo("REVISION");
        assertThat(listed.read("$.data[0].title", String.class)).isEqualTo("Monsoon");
        assertThat(listed.read("$.data[0].body", String.class)).isEqualTo(REVISED);
        assertThat(listed.read("$.data[0].current.body", String.class)).isEqualTo(ORIGINAL);
        assertThat(listed.read("$.data[0].poemChanged", Boolean.class)).isFalse();
        assertThat(poemNow(poemId).read("$.data.body", String.class)).isEqualTo(ORIGINAL);

        // The conversation's record keeps the poem id, not the text.
        assertThat(messageRepository.findAll().stream()
                .filter(m -> id.equals(m.conversationId()) && m.toolUses() != null)
                .flatMap(m -> m.toolUses().stream()).map(u -> u.arguments()).toList())
                .containsExactly("{\"poem_id\":\"" + poemId + "\"}");

        // Applying needs the revision the writer has.
        String proposal = listed.read("$.data[0].id");
        perform(post("/api/v1/literary/proposals/" + proposal + "/apply").content("{\"expectedRevision\":99}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("REVISION_CONFLICT"));
        long revision = poemNow(poemId).read("$.data.revision", Long.class);
        perform(post("/api/v1/literary/proposals/" + proposal + "/apply")
                .content("{\"expectedRevision\":" + revision + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPLIED"))
                .andExpect(jsonPath("$.data.resultPoemId").value(poemId));

        assertThat(poemNow(poemId).read("$.data.body", String.class)).isEqualTo(REVISED);
        DocumentContext versions = json(perform(get("/api/v1/poems/" + poemId + "/versions")));
        assertThat(versions.read("$.data.items[0].kind", String.class)).isEqualTo("BEFORE_COMPANION");
        String versionId = versions.read("$.data.items[0].id");
        assertThat(json(perform(get("/api/v1/poems/" + poemId + "/versions/" + versionId)))
                .read("$.data.body", String.class)).isEqualTo(ORIGINAL);

        // Once applied, it can't be applied or dismissed again.
        perform(post("/api/v1/literary/proposals/" + proposal + "/apply").content("{\"expectedRevision\":" + (revision + 1) + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PROPOSAL_CLOSED"));
        perform(post("/api/v1/literary/proposals/" + proposal + "/dismiss")).andExpect(status().isConflict());
    }

    @Test
    void saysWhenThePoemChangedSinceAndANewerRevisionReplacesTheOlder() throws Exception {
        String poemId = poem(false);
        String id = conversation();
        turn(id, "propose_revision", args("poem_id", poemId, "body", REVISED, "note", "First."));
        turn(id, "propose_revision", args("poem_id", poemId, "body", REVISED + "\nAgain.", "note", "Second."));

        DocumentContext listed = proposals(id);
        assertThat(listed.read("$.data.length()", Integer.class)).isEqualTo(1);
        assertThat(listed.read("$.data[0].note", String.class)).isEqualTo("Second.");

        long revision = poemNow(poemId).read("$.data.revision", Long.class);
        perform(put("/api/v1/poems/" + poemId).content(mapper.writeValueAsString(Map.of("title", "Monsoon",
                "body", ORIGINAL + "\nA line I added.", "status", "DRAFT", "tags", java.util.List.of(),
                "expectedRevision", revision)))).andExpect(status().isOk());
        assertThat(proposals(id).read("$.data[0].poemChanged", Boolean.class)).isTrue();
    }

    @Test
    void refusesWhatItCantSeeOrWhatWouldntChange() throws Exception {
        String secret = poem(true);
        String visible = poem(false);
        String id = conversation();
        assertThat(turn(id, "propose_revision", args("poem_id", secret, "body", REVISED, "note", "x")))
                .contains("\"proposed\":false").contains("no poem with that id");
        assertThat(turn(id, "propose_revision", args("poem_id", visible, "body", ORIGINAL, "note", "x")))
                .contains("\"proposed\":false").contains("nothing would change");
        assertThat(turn(id, "propose_new_poem", args("title", "T", "body", "x", "language", "en", "note", "n",
                "source_poem_id", secret))).contains("\"proposed\":false");
        assertThat(proposals(id).read("$.data.length()", Integer.class)).isZero();
    }

    @Test
    void aPoemKeptAwaySinceCantBeChanged() throws Exception {
        String poemId = poem(false);
        String id = conversation();
        turn(id, "propose_revision", args("poem_id", poemId, "body", REVISED, "note", "x"));
        String proposal = proposals(id).read("$.data[0].id");
        DocumentContext now = poemNow(poemId);
        perform(put("/api/v1/poems/" + poemId).content(mapper.writeValueAsString(Map.of("title", "Monsoon",
                "body", ORIGINAL, "status", "DRAFT", "tags", java.util.List.of(), "aiExcluded", true,
                "expectedRevision", now.read("$.data.revision", Long.class))))).andExpect(status().isOk());

        perform(post("/api/v1/literary/proposals/" + proposal + "/apply")
                .content("{\"expectedRevision\":" + poemNow(poemId).read("$.data.revision", Long.class) + "}"))
                .andExpect(status().isNotFound());
        assertThat(poemNow(poemId).read("$.data.body", String.class)).isEqualTo(ORIGINAL);
    }

    @Test
    void aTranslationBecomesANewDraftAndTheOriginalStays() throws Exception {
        String poemId = poem(false);
        String id = conversation();
        assertThat(turn(id, "propose_new_poem", args("title", "ચોમાસું", "body", "વરસાદ પત્રો લખે છે", "language", "gu",
                "note", "Kept the image.", "source_poem_id", poemId))).contains("\"proposed\":true");

        DocumentContext listed = proposals(id);
        assertThat(listed.read("$.data[0].kind", String.class)).isEqualTo("NEW_POEM");
        assertThat(listed.read("$.data[0].language", String.class)).isEqualTo("gu");
        String proposal = listed.read("$.data[0].id");
        String created = json(perform(post("/api/v1/literary/proposals/" + proposal + "/apply"))
                .andExpect(status().isOk())).read("$.data.resultPoemId");

        DocumentContext poem = poemNow(created);
        assertThat(poem.read("$.data.title", String.class)).isEqualTo("ચોમાસું");
        assertThat(poem.read("$.data.language", String.class)).isEqualTo("gu");
        assertThat(poem.read("$.data.status", String.class)).isEqualTo("DRAFT");
        assertThat(poemNow(poemId).read("$.data.body", String.class)).isEqualTo(ORIGINAL);
    }

    @Test
    void dismissingAndDeletingTheConversation() throws Exception {
        String poemId = poem(false);
        String id = conversation();
        turn(id, "propose_revision", args("poem_id", poemId, "body", REVISED, "note", "x"));
        String proposal = proposals(id).read("$.data[0].id");
        perform(post("/api/v1/literary/proposals/" + proposal + "/dismiss")).andExpect(status().isNoContent());
        assertThat(proposals(id).read("$.data.length()", Integer.class)).isZero();

        turn(id, "propose_new_poem", args("title", "T", "body", "Lines", "language", "en", "note", "n"));
        perform(delete("/api/v1/companion/conversations/" + id)).andExpect(status().isNoContent());
        assertThat(proposalRepository.findAll()).noneMatch(p -> id.equals(p.conversationId()));
    }

    @Test
    void anotherWritersProposalIsNotFound() throws Exception {
        var now = java.time.Instant.now();
        var foreign = proposalRepository.save(new Proposal(null, "someone-else", "c", Proposal.Kind.NEW_POEM, null,
                "T", "Lines", "en", "", null, Proposal.Status.PENDING, null, now, now));
        perform(post("/api/v1/literary/proposals/" + foreign.id() + "/apply")).andExpect(status().isNotFound());
        perform(post("/api/v1/literary/proposals/" + foreign.id() + "/dismiss")).andExpect(status().isNotFound());
        assertThat(proposals("c").read("$.data.length()", Integer.class)).isZero();
    }
}
