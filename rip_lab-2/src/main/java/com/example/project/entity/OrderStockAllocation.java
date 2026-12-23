package com.example.project.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "order_stock_allocations")
public class OrderStockAllocation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private GroceryOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inventory_id")
    private InventoryItem inventory;

    @Column(columnDefinition = "numeric")
    private BigDecimal quantity;

    protected OrderStockAllocation() {
    }

    public OrderStockAllocation(GroceryOrder order, InventoryItem inventory, BigDecimal quantity) {
        this.order = order;
        this.inventory = inventory;
        this.quantity = quantity;
    }

    public Long getId() {
        return id;
    }

    public GroceryOrder getOrder() {
        return order;
    }

    public InventoryItem getInventory() {
        return inventory;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }
}
