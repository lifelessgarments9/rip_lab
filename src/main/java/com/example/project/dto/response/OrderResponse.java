package com.example.project.dto.response;

import com.example.project.entity.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderResponse(
        Long id,
        Long customerId,
        Long cartId,
        BigDecimal totalPrice,
        OrderStatus status,
        LocalDateTime createdAt
) {
}
