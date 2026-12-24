package com.example.project.entity;

import java.math.BigDecimal;

public record CartItem(Long id, Long cartId, Long productId, BigDecimal quantity) {
}
