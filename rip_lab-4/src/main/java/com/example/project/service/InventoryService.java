package com.example.project.service;

import com.example.project.dto.request.StockChangeRequest;
import com.example.project.dto.response.InventoryResponse;
import com.example.project.entity.GroceryProduct;
import com.example.project.entity.InventoryItem;
import com.example.project.exception.BusinessConflictException;
import com.example.project.repository.InventoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@Transactional
public class InventoryService {
    private static final Comparator<InventoryItem> BY_WAREHOUSE =
            Comparator.comparing(InventoryItem::getWarehouse).thenComparing(InventoryItem::getId);

    private final InventoryRepository inventory;
    private final ProductService products;

    public InventoryService(InventoryRepository inventory, ProductService products) {
        this.inventory = inventory;
        this.products = products;
    }

    @Transactional(readOnly = true)
    public List<InventoryResponse> getInventory(Long productId) {
        products.requireActiveProduct(productId);
        return inventory.findByProductId(productId).stream().sorted(BY_WAREHOUSE)
                .map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<InventoryResponse> getAllInventory() {
        return inventory.findByProductDeletedFalseOrderById().stream().map(this::toResponse).toList();
    }

    public InventoryResponse addStock(Long productId, StockChangeRequest request) {
        // Блокировка товара защищает и первую поставку, когда строки склада ещё нет.
        GroceryProduct product = products.lockProduct(productId);
        String warehouse = request.warehouse().trim();
        InventoryItem item = inventory.lockWarehouse(productId, warehouse)
                .orElseGet(() -> new InventoryItem(product, warehouse));
        item.changeQuantity(request.quantity());
        return toResponse(inventory.save(item));
    }

    public InventoryResponse removeStock(Long productId, StockChangeRequest request) {
        products.lockProduct(productId);
        InventoryItem item = inventory.lockWarehouse(productId, request.warehouse().trim())
                .orElseThrow(() -> new BusinessConflictException("No stock exists at the requested warehouse"));
        if (item.getQuantity().compareTo(request.quantity()) < 0) {
            throw new BusinessConflictException("Insufficient stock at the requested warehouse");
        }
        item.changeQuantity(request.quantity().negate());
        return toResponse(item);
    }

    @Transactional(readOnly = true)
    public BigDecimal getAvailableQuantity(Long productId) {
        products.requireActiveProduct(productId);
        return inventory.findByProductId(productId).stream()
                .map(InventoryItem::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Transactional(readOnly = true)
    public boolean isAvailable(Long productId, BigDecimal quantity) {
        return getAvailableQuantity(productId).compareTo(quantity) >= 0;
    }

    public void deductStock(Long productId, BigDecimal quantity) {
        products.lockProduct(productId);
        planAllocation(productId, quantity).forEach(StockAllocation::deduct);
    }

    // Товар уже заблокирован. Порядок блокировки строк не зависит от названий складов.
    public List<StockAllocation> planAllocation(Long productId, BigDecimal quantity) {
        ensurePositiveQuantity(quantity);
        List<InventoryItem> items = inventory.lockStock(productId);
        items.sort(BY_WAREHOUSE);
        List<StockAllocation> allocations = new ArrayList<>();
        BigDecimal remaining = quantity;
        for (InventoryItem item : items) {
            BigDecimal deducted = item.getQuantity().min(remaining);
            if (deducted.signum() > 0) {
                allocations.add(new StockAllocation(item, deducted));
                remaining = remaining.subtract(deducted);
            }
            if (remaining.signum() == 0) {
                return allocations;
            }
        }
        throw new BusinessConflictException("Insufficient stock for product " + productId);
    }

    public void restoreStock(Long productId, BigDecimal quantity) {
        ensurePositiveQuantity(quantity);
        GroceryProduct product = products.lockProduct(productId);
        InventoryItem item = inventory.lockStock(productId).stream().min(BY_WAREHOUSE)
                .orElseGet(() -> new InventoryItem(product, "default"));
        item.changeQuantity(quantity);
        inventory.save(item);
    }

    private void ensurePositiveQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
    }

    private InventoryResponse toResponse(InventoryItem item) {
        return new InventoryResponse(item.getId(), item.getProduct().getId(), item.getWarehouse(),
                item.getQuantity(), item.getUpdatedAt());
    }

    public record StockAllocation(InventoryItem inventory, BigDecimal quantity) {
        public void deduct() {
            inventory.changeQuantity(quantity.negate());
        }
    }
}
