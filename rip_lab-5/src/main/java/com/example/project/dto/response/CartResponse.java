package com.example.project.dto.response;

import com.example.project.entity.CartStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record CartResponse(
        Long id,
        Long customerId,
        LocalDateTime createdAt,
        CartStatus status,
        List<CartItemResponse> items,
        BigDecimal totalPrice
) {
}
