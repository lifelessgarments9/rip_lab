package com.example.project.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "grocery_orders")
public class GroceryOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cart_id")
    private ShoppingCart cart;

    @Column(columnDefinition = "numeric")
    private BigDecimal totalPrice;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    private LocalDateTime createdAt;

    protected GroceryOrder() {
    }

    public GroceryOrder(ShoppingCart cart, BigDecimal totalPrice) {
        this.cart = cart;
        this.totalPrice = totalPrice;
        createdAt = LocalDateTime.now();
        status = OrderStatus.CREATED;
    }

    public void cancel() {
        status = OrderStatus.CANCELLED;
    }

    public Long getId() {
        return id;
    }

    public ShoppingCart getCart() {
        return cart;
    }

    public BigDecimal getTotalPrice() {
        return totalPrice;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
