package com.learnflow.backend.ai.dto;

import com.learnflow.backend.catalog.dto.ProductResponse;
import com.learnflow.backend.order.dto.OrderResponse.ItemResponse;
import com.learnflow.backend.store.SizeGuideService.Advice;
import java.util.List;

public record ChatResponse(
    String mode,
    String answer,
    String suggestedSize,
    List<ProductResponse> products,
    Advice sizeAdvice,
    OrderLookup orderLookup,
    ChatContext context
) {
    public ChatResponse(
        String mode,
        String answer,
        String suggestedSize,
        List<ProductResponse> products
    ) {
        this(mode, answer, suggestedSize, products, null, null, null);
    }

    public ChatResponse(
        String mode,
        String answer,
        String suggestedSize,
        List<ProductResponse> products,
        Advice sizeAdvice
    ) {
        this(mode, answer, suggestedSize, products, sizeAdvice, null, null);
    }

    public ChatResponse withContext(ChatContext state) {
        return new ChatResponse(mode, answer, suggestedSize, products, sizeAdvice, orderLookup, state);
    }

    public record OrderLookup(Long orderId, List<ItemResponse> items) {}
}
