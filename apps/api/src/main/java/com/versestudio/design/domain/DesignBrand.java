package com.versestudio.design.domain;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** The writer's brand kit (PRD DES-08): applied to every design. */
@Document("design_brand")
public record DesignBrand(@Id String userId, String signature, List<String> palette, DesignStyle.Font font,
                          String template, Instant updatedAt) {

    public static final int MAX_SIGNATURE = 60;
    public static final int MAX_PALETTE = 6;

    public static DesignBrand empty(String userId) {
        return new DesignBrand(userId, "", List.of(), DesignStyle.Font.SERIF, "PAPER", null);
    }
}
