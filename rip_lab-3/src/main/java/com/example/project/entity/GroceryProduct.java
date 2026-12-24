package com.example.project.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "grocery_products")
public class GroceryProduct {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private String description;

    private String category;

    private String unit;

    @Column(precision = 12, scale = 2)
    private BigDecimal price;

    private boolean deleted;

    protected GroceryProduct() {
    }

    public GroceryProduct(String name, String description, String category, String unit, BigDecimal price) {
        update(name, description, category, unit, price);
    }

    public void update(String name, String description, String category, String unit, BigDecimal price) {
        this.name = name;
        this.description = description;
        this.category = category;
        this.unit = unit;
        this.price = price;
    }

    public void markDeleted() {
        deleted = true;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getCategory() {
        return category;
    }

    public String getUnit() {
        return unit;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public boolean isDeleted() {
        return deleted;
    }
}
