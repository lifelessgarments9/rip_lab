package com.example.project.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InventoryResponse(
        Long id,
        Long productId,
        String warehouse,
        BigDecimal quantity,
        LocalDateTime updatedAt
) {
}
