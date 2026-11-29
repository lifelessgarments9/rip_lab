package com.example.project.repository;

import com.example.project.entity.InventoryItem;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Repository
public class InventoryRepository {

    private final Map<Long, InventoryItem> items = new ConcurrentHashMap<>();
    private final AtomicLong idSequence = new AtomicLong();

    public InventoryItem save(InventoryItem item) {
        long id = item.id() == null ? idSequence.incrementAndGet() : item.id();
        InventoryItem saved = new InventoryItem(
                id,
                item.productId(),
                item.warehouse(),
                item.quantity(),
                item.updatedAt()
        );
        items.put(id, saved);
        return saved;
    }

    public Optional<InventoryItem> findById(Long id) {
        return Optional.ofNullable(items.get(id));
    }

    public List<InventoryItem> findByProductId(Long productId) {
        return items.values().stream()
                .filter(item -> item.productId().equals(productId))
                .sorted(Comparator.comparing(InventoryItem::warehouse)
                        .thenComparing(InventoryItem::id))
                .toList();
    }

    public List<InventoryItem> findAll() {
        return items.values().stream()
                .sorted(Comparator.comparing(InventoryItem::id))
                .toList();
    }

    public Optional<InventoryItem> findByProductIdAndWarehouse(Long productId, String warehouse) {
        return findByProductId(productId).stream()
                .filter(item -> item.warehouse().equalsIgnoreCase(warehouse))
                .findFirst();
    }

    public void deleteByProductId(Long productId) {
        items.entrySet().removeIf(entry -> entry.getValue().productId().equals(productId));
    }
}
