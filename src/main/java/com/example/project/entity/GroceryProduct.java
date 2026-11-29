package com.example.project.entity;

import java.math.BigDecimal;

public record GroceryProduct(
        Long id,
        String name,
        String description,
        String category,
        String unit,
        BigDecimal price
) {
}
