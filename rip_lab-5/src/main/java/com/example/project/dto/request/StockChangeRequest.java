package com.example.project.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record StockChangeRequest(
        @NotBlank @Size(max = 100) String warehouse,
        @NotNull @DecimalMin(value = "0.0", inclusive = false)
        @Digits(integer = 12, fraction = 3) BigDecimal quantity
) {
}
