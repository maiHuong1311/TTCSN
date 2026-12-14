package com.learnflow.backend.ai.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import jakarta.validation.Valid;

public record ChatRequest(
    @NotBlank @Size(max = 2000) String message,
    @Positive Long orderId,
    @DecimalMin("50") @DecimalMax("250") BigDecimal heightCm,
    @DecimalMin("20") @DecimalMax("350") BigDecimal weightKg,
    @Positive Long productId,
    @Pattern(regexp = "SIZE_AO_NU|SIZE_QUAN_NU|SIZE_CHAN_VAY|SIZE_DAM")
    String sizeChartCode,
    @DecimalMin("30") @DecimalMax("200") BigDecimal bustCm,
    @DecimalMin("30") @DecimalMax("200") BigDecimal waistCm,
    @DecimalMin("30") @DecimalMax("220") BigDecimal hipCm,
    @DecimalMin("20") @DecimalMax("80") BigDecimal shoulderCm,
    @Size(max = 50) String bodyShape,
    boolean allowExternalAi,
    @Size(max = 6) List<@NotNull @Valid Turn> history
) {
    public ChatRequest {
        history = history == null ? List.of() : history;
    }

    public record Turn(
        @NotBlank @Size(max = 2000) String question,
        @Size(max = 2000) String answer
    ) {}

    public ChatRequest(
        String message, Long orderId, BigDecimal heightCm, BigDecimal weightKg,
        Long productId, String sizeChartCode, BigDecimal bustCm, BigDecimal waistCm,
        BigDecimal hipCm, BigDecimal shoulderCm, String bodyShape, boolean allowExternalAi
    ) {
        this(message, orderId, heightCm, weightKg, productId, sizeChartCode,
            bustCm, waistCm, hipCm, shoulderCm, bodyShape, allowExternalAi, List.of());
    }

    public ChatRequest(
        String message,
        Long orderId,
        BigDecimal heightCm,
        BigDecimal weightKg
    ) {
        this(
            message,
            orderId,
            heightCm,
            weightKg,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            false
        );
    }
}
