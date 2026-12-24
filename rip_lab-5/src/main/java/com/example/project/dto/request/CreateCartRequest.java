package com.example.project.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateCartRequest(@NotNull @Positive Long customerId) {
}
