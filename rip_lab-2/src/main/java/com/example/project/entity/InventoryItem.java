package com.example.project.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "inventory_items")
public class InventoryItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id")
    private GroceryProduct product;

    private String warehouse;

    @Column(columnDefinition = "numeric")
    private BigDecimal quantity;

    private LocalDateTime updatedAt;

    protected InventoryItem() {
    }

    public InventoryItem(GroceryProduct product, String warehouse) {
        this.product = product;
        this.warehouse = warehouse;
        quantity = BigDecimal.ZERO;
    }

    public void changeQuantity(BigDecimal delta) {
        quantity = quantity.add(delta);
        updatedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public GroceryProduct getProduct() {
        return product;
    }

    public String getWarehouse() {
        return warehouse;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
