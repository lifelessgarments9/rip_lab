package com.example.project.entity;

import java.time.LocalDateTime;

public record ShoppingCart(Long id, Long customerId, LocalDateTime createdAt, CartStatus status) {
}
