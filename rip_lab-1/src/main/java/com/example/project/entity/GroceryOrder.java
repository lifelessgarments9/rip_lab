package com.example.project.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record GroceryOrder(
        Long id,
        Long customerId,
        Long cartId,
        BigDecimal totalPrice,
        OrderStatus status,
        LocalDateTime createdAt
) {
}
