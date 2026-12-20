package com.versestudio.ai.application;

import java.math.BigDecimal;

/** An image model (design backgrounds). The production implementation is Gemini. */
public interface ImageProvider {

    /** @param bytes the encoded image; @param mimeType e.g. image/jpeg */
    record GeneratedImage(byte[] bytes, String mimeType) {
    }

    /**
     * One image for a prompt, in an aspect ratio such as {@code 4:5}.
     *
     * @throws AiUnavailableException when the provider fails or returns no image
     */
    GeneratedImage generate(String prompt, String aspectRatio);

    String model();

    BigDecimal pricePerImageUsd();
}
