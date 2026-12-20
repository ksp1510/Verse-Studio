package com.versestudio.ai.infrastructure;

import com.versestudio.ai.application.AiUnavailableException;
import com.versestudio.ai.application.GeminiProperties;
import com.versestudio.ai.application.ImageProvider;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gemini image generation over REST (Interactions API: {@code POST /interactions} with a
 * {@code response_format} of type image). The image is found wherever the answer puts it:
 * a block {@code {"type":"image","data":…}} or an {@code inlineData}/{@code inline_data}
 * part, so a change between Gemini's answer shapes doesn't break it.
 */
public class GeminiImageProvider implements ImageProvider {

    /** Ratios Gemini has documented for every image model, used when a newer ratio is refused. */
    private static final Map<String, String> FALLBACK_RATIO = Map.of("4:5", "3:4", "9:16", "3:4");
    private static final Set<String> IMAGE_PARTS = Set.of("inlineData", "inline_data");

    private final GeminiProperties properties;
    private final HttpClient http;
    private final JsonMapper json;

    public GeminiImageProvider(GeminiProperties properties, JsonMapper json) {
        this(properties, json, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    GeminiImageProvider(GeminiProperties properties, JsonMapper json, HttpClient http) {
        this.properties = properties;
        this.json = json;
        this.http = http;
    }

    @Override
    public String model() {
        return properties.model();
    }

    @Override
    public BigDecimal pricePerImageUsd() {
        return properties.pricePerImageUsd();
    }

    @Override
    public GeneratedImage generate(String prompt, String aspectRatio) {
        HttpResponse<String> response = send(prompt, aspectRatio);
        if (response.statusCode() == 400 && FALLBACK_RATIO.containsKey(aspectRatio)
                && response.body() != null && response.body().toLowerCase(java.util.Locale.ROOT).contains("aspect")) {
            response = send(prompt, FALLBACK_RATIO.get(aspectRatio));
        }
        if (response.statusCode() / 100 != 2) {
            throw new AiUnavailableException("Gemini answered " + response.statusCode() + ": "
                    + abbreviate(response.body()), null);
        }
        return image(response.body());
    }

    private HttpResponse<String> send(String prompt, String aspectRatio) {
        Map<String, Object> format = new LinkedHashMap<>();
        format.put("type", "image");
        format.put("mime_type", "image/jpeg");
        format.put("aspect_ratio", aspectRatio);
        format.put("image_size", properties.imageSize());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.model());
        body.put("input", prompt);
        body.put("response_format", format);
        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.baseUrl().replaceAll("/+$", "") + "/interactions"))
                .timeout(properties.timeout())
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", properties.apiKey())
                .header("Api-Revision", properties.apiRevision())
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException ex) {
            throw new AiUnavailableException("Gemini couldn't be reached", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AiUnavailableException("interrupted while waiting for Gemini", ex);
        }
    }

    GeneratedImage image(String body) {
        Object answer;
        try {
            answer = json.readValue(body, Object.class);
        } catch (JacksonException ex) {
            throw new AiUnavailableException("Gemini's answer wasn't JSON", ex);
        }
        Map<?, ?> found = find(answer, false);
        if (found == null) {
            throw new AiUnavailableException("Gemini returned no image (it may have declined the prompt): "
                    + abbreviate(body), null);
        }
        Object mime = found.get("mime_type") != null ? found.get("mime_type") : found.get("mimeType");
        try {
            return new GeneratedImage(Base64.getDecoder().decode(((String) found.get("data")).replaceAll("\\s", "")),
                    mime instanceof String m && !m.isBlank() ? m : "image/jpeg");
        } catch (IllegalArgumentException ex) {
            throw new AiUnavailableException("Gemini's image wasn't valid base64", ex);
        }
    }

    /** The first object holding base64 image data: a typed image block, or the value of an inline-data part. */
    private static Map<?, ?> find(Object node, boolean inImagePart) {
        if (node instanceof Map<?, ?> map) {
            if (map.get("data") instanceof String && (inImagePart || "image".equals(map.get("type")))) {
                return map;
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                Map<?, ?> inner = find(entry.getValue(), IMAGE_PARTS.contains(String.valueOf(entry.getKey())));
                if (inner != null) {
                    return inner;
                }
            }
        } else if (node instanceof List<?> list) {
            for (Object item : list) {
                Map<?, ?> inner = find(item, false);
                if (inner != null) {
                    return inner;
                }
            }
        }
        return null;
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        String flat = text.replaceAll("\\s+", " ");
        return flat.length() > 300 ? flat.substring(0, 300) + "…" : flat;
    }
}
