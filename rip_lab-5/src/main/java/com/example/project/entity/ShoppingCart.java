package com.example.project.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "shopping_carts")
public class ShoppingCart {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long customerId;

    private LocalDateTime createdAt;

    @Enumerated(EnumType.STRING)
    private CartStatus status;

    @OneToMany(mappedBy = "cart")
    @OrderBy("id ASC")
    private List<CartItem> items = new ArrayList<>();

    protected ShoppingCart() {
    }

    public ShoppingCart(Long customerId) {
        this.customerId = customerId;
        createdAt = LocalDateTime.now();
        status = CartStatus.ACTIVE;
    }

    public void checkOut() {
        status = CartStatus.CHECKED_OUT;
    }

    public List<CartItem> getItems() {
        return items;
    }

    public Long getId() {
        return id;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public CartStatus getStatus() {
        return status;
    }
}
