package com.example.project.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record UpdateCartItemRequest(@NotNull @Positive BigDecimal quantity) {
}
