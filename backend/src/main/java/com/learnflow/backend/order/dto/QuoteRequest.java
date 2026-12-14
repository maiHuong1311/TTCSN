package com.learnflow.backend.order.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record QuoteRequest(@Size(max = 50) String couponCode, List<@NotNull @Positive Long> cartItemIds) {}
