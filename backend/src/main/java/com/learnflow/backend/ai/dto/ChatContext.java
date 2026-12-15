package com.learnflow.backend.ai.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

/** Conversation state carried by the caller. Identifiers must be resolved against the catalog again. */
public record ChatContext(
    @NotNull Intent intent,
    @NotNull Stage stage,
    @Positive Long productId,
    @Pattern(regexp = ChatContext.CHART_CODES) String sizeChartCode,
    @Valid Measurements measurements,
    @Size(max = 8) List<@NotNull @Positive Long> suggestedProductIds,
    @Size(max = 8) List<@NotNull @Positive Long> choiceProductIds
) {
    static final String CHART_CODES = "SIZE_AO_NU|SIZE_QUAN_NU|SIZE_CHAN_VAY|SIZE_DAM";

    public enum Intent { OUTFIT, STYLING, SEARCH, PRODUCT, SIZE, MATERIAL, COLOR, ORDER, POLICY }
    public enum Stage { ANSWERED, SELECT_PRODUCT, CONFIRM_PRODUCT, ASK_PURPOSE, ASK_MEASUREMENTS, ASK_ORDER_ID }

    public ChatContext {
        if (measurements == null) measurements = new Measurements(null, null, null, null, null, null);
        if (suggestedProductIds == null) suggestedProductIds = List.of();
        if (choiceProductIds == null) choiceProductIds = List.of();
    }

    public record Measurements(
        @DecimalMin("50") @DecimalMax("250") BigDecimal heightCm,
        @DecimalMin("20") @DecimalMax("350") BigDecimal weightKg,
        @DecimalMin("30") @DecimalMax("200") BigDecimal bustCm,
        @DecimalMin("30") @DecimalMax("200") BigDecimal waistCm,
        @DecimalMin("30") @DecimalMax("220") BigDecimal hipCm,
        @DecimalMin("20") @DecimalMax("80") BigDecimal shoulderCm
    ) {}
}
