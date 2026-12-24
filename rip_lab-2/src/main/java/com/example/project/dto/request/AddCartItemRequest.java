package com.example.project.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record AddCartItemRequest(
        @NotNull @Positive Long productId,
        @NotNull @Positive BigDecimal quantity
) {
}
