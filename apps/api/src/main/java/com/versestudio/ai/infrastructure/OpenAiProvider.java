package com.versestudio.ai.infrastructure;

import com.openai.models.embeddings.CreateEmbeddingResponse;
import com.openai.models.embeddings.Embedding;
import com.openai.models.embeddings.EmbeddingCreateParams;
import com.versestudio.ai.application.EmbeddingProvider;
import com.openai.client.OpenAIClient;
import com.openai.core.JsonValue;
import com.openai.core.http.StreamResponse;
import com.openai.errors.OpenAIException;
import com.openai.errors.OpenAIServiceException;
import com.openai.models.Reasoning;
import com.openai.models.ReasoningEffort;
import com.openai.models.responses.EasyInputMessage;
import com.openai.models.responses.FunctionTool;
import com.openai.models.responses.Response;
import com.openai.models.responses.ResponseCreateParams;
import com.openai.models.responses.ResponseFormatTextJsonSchemaConfig;
import com.openai.models.responses.ResponseFunctionToolCall;
import com.openai.models.responses.ResponseIncludable;
import com.openai.models.responses.ResponseInputItem;
import com.openai.models.responses.ResponseOutputItem;
import com.openai.models.responses.ResponseOutputMessage;
import com.openai.models.responses.ResponseStreamEvent;
import com.openai.models.responses.ResponseTextConfig;
import com.openai.models.responses.ResponseUsage;
import com.openai.models.responses.Tool;
import com.versestudio.ai.application.AiItem;
import com.versestudio.ai.application.AiProvider;
import com.versestudio.ai.application.AiRequest;
import com.versestudio.ai.application.AiStreamListener;
import com.versestudio.ai.application.AiTool;
import com.versestudio.ai.application.AiTurn;
import com.versestudio.ai.application.AiUnavailableException;
import com.versestudio.ai.application.AiUsage;
import com.versestudio.ai.application.ModelSpec;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * {@link AiProvider} on OpenAI's Responses API with streaming and function tools
 * (ADR 0005 §1). Requests are sent with {@code store: false}: OpenAI keeps no
 * conversation state, and our database is the only history. The model's reasoning
 * is requested encrypted so it can be passed back between tool rounds without storing it.
 */
public class OpenAiProvider implements AiProvider, EmbeddingProvider {

    private final OpenAIClient client;

    public OpenAiProvider(OpenAIClient client) {
        this.client = client;
    }

    /** The Embeddings API, as floats, shortened to {@code dimensions}; one request for all inputs. */
    @Override
    public Embeddings embed(String model, int dimensions, List<String> inputs) {
        try {
            CreateEmbeddingResponse response = client.embeddings().create(EmbeddingCreateParams.builder()
                    .model(model)
                    .dimensions(dimensions)
                    .encodingFormat(EmbeddingCreateParams.EncodingFormat.FLOAT)
                    .inputOfArrayOfStrings(inputs)
                    .build());
            float[][] vectors = new float[inputs.size()][];
            for (Embedding embedding : response.data()) {
                List<Float> values = embedding.embedding();
                float[] vector = new float[values.size()];
                for (int i = 0; i < vector.length; i++) {
                    vector[i] = values.get(i);
                }
                vectors[(int) embedding.index()] = vector;
            }
            for (float[] vector : vectors) {
                if (vector == null) {
                    throw new AiUnavailableException("embedding response was missing a vector", null);
                }
            }
            return new Embeddings(List.of(vectors), response.usage().promptTokens());
        } catch (OpenAIServiceException ex) {
            throw new AiUnavailableException("HTTP " + ex.statusCode() + " from OpenAI", ex);
        } catch (OpenAIException ex) {
            throw new AiUnavailableException(ex.getClass().getSimpleName() + ": " + ex.getMessage(), ex);
        }
    }

    @Override
    public AiTurn respond(ModelSpec model, AiRequest request, AiStreamListener listener) {
        ResponseCreateParams params = params(model, request);
        StringBuilder text = new StringBuilder();
        Response finished = null;
        boolean truncated = false;
        try (StreamResponse<ResponseStreamEvent> stream = client.responses().createStreaming(params)) {
            var events = stream.stream().iterator();
            while (events.hasNext()) {
                ResponseStreamEvent event = events.next();
                if (event.isOutputTextDelta()) {
                    String delta = event.asOutputTextDelta().delta();
                    text.append(delta);
                    listener.onTextDelta(delta);
                } else if (event.isCompleted()) {
                    finished = event.asCompleted().response();
                } else if (event.isIncomplete()) {
                    finished = event.asIncomplete().response();
                    truncated = true;
                } else if (event.isFailed()) {
                    String reason = event.asFailed().response().error().map(e -> e.code() + ": " + e.message())
                            .orElse("no reason given");
                    throw new AiUnavailableException("response failed: " + reason, null);
                } else if (event.isError()) {
                    var error = event.asError();
                    throw new AiUnavailableException("stream error: " + error.code().orElse("?") + " "
                            + error.message(), null);
                }
            }
        } catch (OpenAIServiceException ex) {
            throw new AiUnavailableException("HTTP " + ex.statusCode() + " from OpenAI", ex);
        } catch (OpenAIException ex) {
            throw new AiUnavailableException(ex.getClass().getSimpleName() + ": " + ex.getMessage(), ex);
        }
        if (finished == null) {
            throw new AiUnavailableException("stream ended without a finished response", null);
        }
        return turn(finished, text.toString(), truncated);
    }

    ResponseCreateParams params(ModelSpec model, AiRequest request) {
        var builder = ResponseCreateParams.builder()
                .model(model.name())
                .instructions(request.instructions())
                .inputOfResponse(request.input().stream().map(OpenAiProvider::inputItem).toList())
                .store(false)
                .maxOutputTokens(request.maxOutputTokens());
        if (!request.tools().isEmpty()) {
            builder.tools(request.tools().stream().map(OpenAiProvider::tool).toList());
            builder.parallelToolCalls(true);
        }
        if (request.responseSchema() != null) {
            var schema = ResponseFormatTextJsonSchemaConfig.Schema.builder();
            request.responseSchema().schema().forEach((key, value) -> schema.putAdditionalProperty(key, JsonValue.from(value)));
            builder.text(ResponseTextConfig.builder()
                    .format(ResponseFormatTextJsonSchemaConfig.builder()
                            .name(request.responseSchema().name())
                            .schema(schema.build())
                            .strict(true)
                            .build())
                    .build());
        }
        if (model.reasoningEffort() != null) {
            builder.reasoning(Reasoning.builder().effort(ReasoningEffort.of(model.reasoningEffort())).build());
            builder.addInclude(ResponseIncludable.REASONING_ENCRYPTED_CONTENT);
        }
        return builder.build();
    }

    private static ResponseInputItem inputItem(AiItem item) {
        return switch (item) {
            case AiItem.UserMessage m -> message(EasyInputMessage.Role.USER, m.text());
            case AiItem.AssistantMessage m -> message(EasyInputMessage.Role.ASSISTANT, m.text());
            case AiItem.ToolCall c -> ResponseInputItem.ofFunctionCall(ResponseFunctionToolCall.builder()
                    .callId(c.callId()).name(c.name()).arguments(c.arguments()).build());
            case AiItem.ToolResult r -> ResponseInputItem.ofFunctionCallOutput(ResponseInputItem.FunctionCallOutput
                    .builder().callId(r.callId()).output(r.output()).build());
            case AiItem.ProviderItem p -> (ResponseInputItem) p.value();
        };
    }

    private static ResponseInputItem message(EasyInputMessage.Role role, String text) {
        return ResponseInputItem.ofEasyInputMessage(EasyInputMessage.builder().role(role).content(text).build());
    }

    private static Tool tool(AiTool tool) {
        var parameters = FunctionTool.Parameters.builder();
        tool.parameters().forEach((key, value) -> parameters.putAdditionalProperty(key, JsonValue.from(value)));
        return Tool.ofFunction(FunctionTool.builder()
                .name(tool.name())
                .description(tool.description())
                .parameters(parameters.build())
                .strict(false)
                .build());
    }

    private static AiTurn turn(Response response, String streamedText, boolean truncated) {
        List<AiItem.ToolCall> calls = new ArrayList<>();
        List<AiItem> output = new ArrayList<>();
        String text = streamedText;
        for (ResponseOutputItem item : response.output()) {
            if (item.isFunctionCall()) {
                ResponseFunctionToolCall call = item.asFunctionCall();
                var toolCall = new AiItem.ToolCall(call.callId(), call.name(), call.arguments());
                calls.add(toolCall);
                output.add(toolCall);
            } else if (item.isMessage()) {
                String said = messageText(item.asMessage());
                if (!said.isEmpty()) {
                    output.add(new AiItem.AssistantMessage(said));
                }
                if (text.isEmpty()) {
                    text = said; // no deltas arrived (shouldn't happen when streaming)
                }
            } else if (item.isReasoning()) {
                output.add(new AiItem.ProviderItem(ResponseInputItem.ofReasoning(item.asReasoning())));
            }
        }
        return new AiTurn(text, calls, output, usage(response), truncated);
    }

    private static String messageText(ResponseOutputMessage message) {
        return message.content().stream()
                .filter(ResponseOutputMessage.Content::isOutputText)
                .map(content -> content.asOutputText().text())
                .collect(Collectors.joining());
    }

    private static AiUsage usage(Response response) {
        return response.usage().map((ResponseUsage usage) -> new AiUsage(usage.inputTokens(),
                usage.inputTokensDetails().cachedTokens(), usage.outputTokens())).orElse(AiUsage.NONE);
    }

}
