package com.example.project.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InventoryItem(
        Long id,
        Long productId,
        String warehouse,
        BigDecimal quantity,
        LocalDateTime updatedAt
) {
}
