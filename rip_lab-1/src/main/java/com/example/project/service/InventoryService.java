package com.example.project.service;

import com.example.project.dto.request.StockChangeRequest;
import com.example.project.dto.response.InventoryResponse;
import com.example.project.entity.InventoryItem;
import com.example.project.exception.BusinessConflictException;
import com.example.project.exception.ResourceNotFoundException;
import com.example.project.repository.InventoryRepository;
import com.example.project.repository.ProductRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class InventoryService {

    private final InventoryRepository inventoryRepository;
    private final ProductRepository productRepository;

    public InventoryService(InventoryRepository inventoryRepository, ProductRepository productRepository) {
        this.inventoryRepository = inventoryRepository;
        this.productRepository = productRepository;
    }

    public synchronized List<InventoryResponse> getInventory(Long productId) {
        ensureProductExists(productId);
        return inventoryRepository.findByProductId(productId).stream()
                .map(this::toResponse)
                .toList();
    }

    public synchronized List<InventoryResponse> getAllInventory() {
        return inventoryRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    public synchronized InventoryResponse addStock(Long productId, StockChangeRequest request) {
        ensureProductExists(productId);
        String warehouse = request.warehouse().trim();
        InventoryItem item = inventoryRepository.findByProductIdAndWarehouse(productId, warehouse)
                .map(existing -> new InventoryItem(
                        existing.id(),
                        productId,
                        existing.warehouse(),
                        existing.quantity().add(request.quantity()),
                        LocalDateTime.now()
                ))
                .orElseGet(() -> new InventoryItem(
                        null,
                        productId,
                        warehouse,
                        request.quantity(),
                        LocalDateTime.now()
                ));
        return toResponse(inventoryRepository.save(item));
    }

    public synchronized InventoryResponse removeStock(Long productId, StockChangeRequest request) {
        ensureProductExists(productId);
        InventoryItem item = inventoryRepository.findByProductIdAndWarehouse(productId, request.warehouse().trim())
                .orElseThrow(() -> new BusinessConflictException("No stock exists at the requested warehouse"));
        if (item.quantity().compareTo(request.quantity()) < 0) {
            throw new BusinessConflictException("Insufficient stock at the requested warehouse");
        }
        InventoryItem updated = new InventoryItem(
                item.id(),
                item.productId(),
                item.warehouse(),
                item.quantity().subtract(request.quantity()),
                LocalDateTime.now()
        );
        return toResponse(inventoryRepository.save(updated));
    }

    public synchronized BigDecimal getAvailableQuantity(Long productId) {
        ensureProductExists(productId);
        return inventoryRepository.findByProductId(productId).stream()
                .map(InventoryItem::quantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public boolean isAvailable(Long productId, BigDecimal quantity) {
        return getAvailableQuantity(productId).compareTo(quantity) >= 0;
    }

    public synchronized void deductStock(Long productId, BigDecimal quantity) {
        allocateStock(productId, quantity);
    }

    synchronized List<StockAllocation> allocateStock(Long productId, BigDecimal quantity) {
        ensurePositiveQuantity(quantity);
        ensureProductExists(productId);
        List<InventoryItem> items = inventoryRepository.findByProductId(productId);
        BigDecimal available = items.stream()
                .map(InventoryItem::quantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (available.compareTo(quantity) < 0) {
            throw new BusinessConflictException("Insufficient stock for product " + productId);
        }

        List<StockAllocation> allocations = new ArrayList<>();
        BigDecimal remaining = quantity;
        for (InventoryItem item : items) {
            BigDecimal deducted = item.quantity().min(remaining);
            if (deducted.signum() > 0) {
                inventoryRepository.save(new InventoryItem(
                        item.id(),
                        item.productId(),
                        item.warehouse(),
                        item.quantity().subtract(deducted),
                        LocalDateTime.now()
                ));
                allocations.add(new StockAllocation(productId, item.warehouse(), deducted));
                remaining = remaining.subtract(deducted);
            }
            if (remaining.signum() == 0) {
                break;
            }
        }
        return allocations;
    }

    synchronized void restoreAllocations(List<StockAllocation> allocations) {
        for (StockAllocation allocation : allocations) {
            addStock(allocation.productId(), new StockChangeRequest(allocation.warehouse(), allocation.quantity()));
        }
    }

    public synchronized void restoreStock(Long productId, BigDecimal quantity) {
        ensurePositiveQuantity(quantity);
        ensureProductExists(productId);
        List<InventoryItem> items = inventoryRepository.findByProductId(productId);
        String warehouse = items.isEmpty() ? "default" : items.get(0).warehouse();
        StockChangeRequest request = new StockChangeRequest(warehouse, quantity);
        addStock(productId, request);
    }

    private void ensureProductExists(Long productId) {
        if (!productRepository.existsById(productId)) {
            throw new ResourceNotFoundException("Product " + productId + " was not found");
        }
    }

    private void ensurePositiveQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
    }

    private InventoryResponse toResponse(InventoryItem item) {
        return new InventoryResponse(
                item.id(),
                item.productId(),
                item.warehouse(),
                item.quantity(),
                item.updatedAt()
        );
    }

    record StockAllocation(Long productId, String warehouse, BigDecimal quantity) {
    }
}
