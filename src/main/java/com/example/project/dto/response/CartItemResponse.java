package com.example.project.dto.response;

import java.math.BigDecimal;

public record CartItemResponse(
        Long id,
        Long cartId,
        Long productId,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal subtotal
) {
}
