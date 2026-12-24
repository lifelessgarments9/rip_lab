package com.example.project.service;

import com.example.project.dto.request.CreateProductRequest;
import com.example.project.dto.request.UpdateProductRequest;
import com.example.project.dto.response.ProductResponse;
import com.example.project.entity.GroceryProduct;
import com.example.project.exception.BusinessConflictException;
import com.example.project.exception.ResourceNotFoundException;
import com.example.project.repository.InventoryRepository;
import com.example.project.repository.OrderStockAllocationRepository;
import com.example.project.repository.ProductRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class ProductService {
    private final ProductRepository products;
    private final InventoryRepository inventory;
    private final OrderStockAllocationRepository allocations;

    public ProductService(ProductRepository products, InventoryRepository inventory,
                          OrderStockAllocationRepository allocations) {
        this.products = products;
        this.inventory = inventory;
        this.allocations = allocations;
    }

    @CacheEvict(cacheNames = "products", allEntries = true)
    public ProductResponse createProduct(CreateProductRequest request) {
        GroceryProduct product = new GroceryProduct(request.name().trim(), request.description(),
                request.category().trim(), request.unit().trim(), request.price());
        return toResponse(products.save(product));
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "products", key = "#root.target.catalogKey(#category)")
    public List<ProductResponse> getAllProducts(String category) {
        var result = category == null || category.isBlank()
                ? products.findByDeletedFalseOrderById()
                : products.findByCategory(category.trim());
        return result.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "product", key = "#id")
    public ProductResponse getProductById(Long id) {
        return toResponse(products.findByIdAndDeletedFalse(id).orElseThrow(() -> missing(id)));
    }

    public String catalogKey(String category) {
        return category == null || category.isBlank()
                ? "all" : "category:" + category.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional(readOnly = true)
    public void requireActiveProduct(Long id) {
        if (!products.existsByIdAndDeletedFalse(id)) {
            throw missing(id);
        }
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "product", key = "#id"),
            @CacheEvict(cacheNames = "products", allEntries = true)
    })
    public ProductResponse updateProduct(Long id, UpdateProductRequest request) {
        GroceryProduct product = lockProduct(id);
        product.update(request.name().trim(), request.description(), request.category().trim(),
                request.unit().trim(), request.price());
        return toResponse(product);
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "product", key = "#id"),
            @CacheEvict(cacheNames = "products", allEntries = true)
    })
    public void deleteProduct(Long id) {
        GroceryProduct product = lockProduct(id);
        if (inventory.lockStock(id).stream().anyMatch(item -> item.getQuantity().signum() > 0)) {
            throw new BusinessConflictException("Cannot delete a product that has stock in inventory");
        }
        if (allocations.hasOutstandingStock(id)) {
            throw new BusinessConflictException("Cannot delete a product in an order that can still be cancelled");
        }
        product.markDeleted();
    }

    public GroceryProduct lockProduct(Long id) {
        return products.lockActive(id).orElseThrow(() -> missing(id));
    }

    private ResourceNotFoundException missing(Long id) {
        return new ResourceNotFoundException("Product " + id + " was not found");
    }

    private ProductResponse toResponse(GroceryProduct product) {
        return new ProductResponse(product.getId(), product.getName(), product.getDescription(),
                product.getCategory(), product.getUnit(), product.getPrice());
    }
}
