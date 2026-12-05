package com.versestudio.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.sun.net.httpserver.HttpServer;
import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.AiRequest;
import com.versestudio.ai.application.AiStreamListener;
import com.versestudio.ai.application.AiTool;
import com.versestudio.ai.application.AiTurn;
import com.versestudio.ai.application.AiUnavailableException;
import com.versestudio.ai.application.ModelSpec;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The OpenAI adapter against a local server replaying recorded Responses API streams. */
class OpenAiProviderTest {

    private static final AiTool COUNT = new AiTool("count_poems", "Count poems with a tag",
            Map.of("type", "object", "properties", Map.of("tag", Map.of("type", "string")), "required", List.of("tag")));

    private HttpServer server;
    private volatile String requestBody;
    private volatile int status = 200;
    private volatile String reply;
    private OpenAiProvider provider;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/responses", exchange -> {
            requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] body = reply.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", status == 200 ? "text/event-stream" : "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        provider = new OpenAiProvider(OpenAIOkHttpClient.builder()
                .apiKey("test-key")
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1")
                .timeout(Duration.ofSeconds(5))
                .maxRetries(0)
                .build());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static String fixture(String name) throws IOException {
        try (InputStream in = OpenAiProviderTest.class.getResourceAsStream("/openai/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private AiTurn respond(ModelSpec model, AiRequest request, AiStreamListener listener) {
        return provider.respond(model, request, listener);
    }

    private DocumentContext sent() {
        return JsonPath.parse(requestBody);
    }

    @Test
    void streamsTheReplyAndReportsUsage() throws IOException {
        reply = fixture("text-reply.sse");
        StringBuilder streamed = new StringBuilder();

        AiTurn turn = respond(new ModelSpec("gpt-test", null),
                new AiRequest("Be brief.", List.of(new AiItem.UserMessage("Say hello")), List.of(), 200), streamed::append);

        assertThat(turn.text()).isNotBlank().isEqualTo(streamed.toString());
        assertThat(turn.toolCalls()).isEmpty();
        assertThat(turn.output()).containsExactly(new AiItem.AssistantMessage(turn.text()));
        assertThat(turn.usage().inputTokens()).isPositive();
        assertThat(turn.usage().outputTokens()).isPositive();
        assertThat(turn.truncated()).isFalse();

        assertThat(sent().read("$.model", String.class)).isEqualTo("gpt-test");
        assertThat(sent().read("$.store", Boolean.class)).as("OpenAI keeps nothing").isFalse();
        assertThat(sent().read("$.stream", Boolean.class)).isTrue();
        assertThat(sent().read("$.instructions", String.class)).isEqualTo("Be brief.");
        assertThat(sent().read("$.max_output_tokens", Integer.class)).isEqualTo(200);
        assertThat(sent().read("$.input[0].role", String.class)).isEqualTo("user");
        assertThat(sent().read("$.input[0].content", String.class)).isEqualTo("Say hello");
        assertThat(requestBody).doesNotContain("\"tools\"", "\"reasoning\"");
    }

    @Test
    void returnsToolCallsAndSendsToolsAndReasoningSettings() throws IOException {
        reply = fixture("tool-call.sse");

        AiTurn turn = respond(new ModelSpec("gpt-test", "low"),
                new AiRequest("Use tools.", List.of(new AiItem.UserMessage("How many about rain?")), List.of(COUNT), 500),
                AiStreamListener.IGNORE);

        assertThat(turn.text()).isEmpty();
        assertThat(turn.toolCalls()).singleElement().satisfies(call -> {
            assertThat(call.name()).isEqualTo("count_poems");
            assertThat(call.arguments()).isEqualTo("{\"tag\":\"rain\"}");
            assertThat(call.callId()).startsWith("call_");
        });
        assertThat(sent().read("$.tools[0].type", String.class)).isEqualTo("function");
        assertThat(sent().read("$.tools[0].name", String.class)).isEqualTo("count_poems");
        assertThat(sent().read("$.tools[0].parameters.properties.tag.type", String.class)).isEqualTo("string");
        assertThat(sent().read("$.reasoning.effort", String.class)).isEqualTo("low");
        assertThat(sent().read("$.include[0]", String.class)).isEqualTo("reasoning.encrypted_content");
    }

    @Test
    void sendsToolCallsAndResultsBackInOrder() throws IOException {
        reply = fixture("text-reply.sse");
        var call = new AiItem.ToolCall("call_1", "count_poems", "{\"tag\":\"rain\"}");

        respond(new ModelSpec("gpt-test", null), new AiRequest("Use tools.", List.of(
                new AiItem.UserMessage("How many?"), new AiItem.AssistantMessage("Let me look."), call,
                new AiItem.ToolResult("call_1", "{\"count\":7}")), List.of(COUNT), 500), AiStreamListener.IGNORE);

        assertThat(sent().read("$.input[1].role", String.class)).isEqualTo("assistant");
        assertThat(sent().read("$.input[2].type", String.class)).isEqualTo("function_call");
        assertThat(sent().read("$.input[2].call_id", String.class)).isEqualTo("call_1");
        assertThat(sent().read("$.input[2].arguments", String.class)).isEqualTo("{\"tag\":\"rain\"}");
        assertThat(sent().read("$.input[3].type", String.class)).isEqualTo("function_call_output");
        assertThat(sent().read("$.input[3].output", String.class)).isEqualTo("{\"count\":7}");
    }

    @Test
    void aReplyCutOffAtTheTokenLimitIsMarkedTruncated() throws IOException {
        reply = fixture("text-reply.sse")
                .replace("event: response.completed", "event: response.incomplete")
                .replace("\"type\":\"response.completed\"", "\"type\":\"response.incomplete\"");

        AiTurn turn = respond(new ModelSpec("gpt-test", null),
                new AiRequest("x", List.of(new AiItem.UserMessage("x")), List.of(), 10), AiStreamListener.IGNORE);

        assertThat(turn.truncated()).isTrue();
    }

    @Test
    void aServerErrorBecomesUnavailable() {
        status = 500;
        reply = "{\"error\":{\"message\":\"boom\",\"type\":\"server_error\"}}";

        assertThatThrownBy(() -> respond(new ModelSpec("gpt-test", null),
                new AiRequest("x", List.of(new AiItem.UserMessage("x")), List.of(), 10), AiStreamListener.IGNORE))
                .isInstanceOfSatisfying(AiUnavailableException.class,
                        ex -> assertThat(ex.detail()).contains("500"));
    }

    @Test
    void aFailedResponseBecomesUnavailable() throws IOException {
        String completed = fixture("text-reply.sse");
        int at = completed.indexOf("event: response.created");
        int end = completed.indexOf("\n\n", at);
        reply = completed.substring(at, end + 2)
                .replace("response.created", "response.failed")
                .replace("\"status\":\"in_progress\"", "\"status\":\"failed\"")
                .replace("\"error\":null", "\"error\":{\"code\":\"server_error\",\"message\":\"overloaded\"}");

        assertThatThrownBy(() -> respond(new ModelSpec("gpt-test", null),
                new AiRequest("x", List.of(new AiItem.UserMessage("x")), List.of(), 10), AiStreamListener.IGNORE))
                .isInstanceOfSatisfying(AiUnavailableException.class,
                        ex -> assertThat(ex.detail()).contains("overloaded"));
    }

    @Test
    void aStreamThatEndsEarlyBecomesUnavailable() throws IOException {
        String full = fixture("text-reply.sse");
        reply = full.substring(0, full.indexOf("event: response.completed"));

        assertThatThrownBy(() -> respond(new ModelSpec("gpt-test", null),
                new AiRequest("x", List.of(new AiItem.UserMessage("x")), List.of(), 10), AiStreamListener.IGNORE))
                .isInstanceOf(AiUnavailableException.class);
    }
}
