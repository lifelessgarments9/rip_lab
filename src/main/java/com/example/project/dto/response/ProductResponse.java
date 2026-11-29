package com.example.project.dto.response;

import java.math.BigDecimal;

public record ProductResponse(
        Long id,
        String name,
        String description,
        String category,
        String unit,
        BigDecimal price
) {
}
