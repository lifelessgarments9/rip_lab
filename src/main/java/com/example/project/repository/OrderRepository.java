package com.example.project.repository;

import com.example.project.entity.GroceryOrder;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Repository
public class OrderRepository {

    private final Map<Long, GroceryOrder> orders = new ConcurrentHashMap<>();
    private final AtomicLong idSequence = new AtomicLong();

    public GroceryOrder save(GroceryOrder order) {
        long id = order.id() == null ? idSequence.incrementAndGet() : order.id();
        GroceryOrder saved = new GroceryOrder(
                id, order.customerId(), order.cartId(), order.totalPrice(), order.status(), order.createdAt()
        );
        orders.put(id, saved);
        return saved;
    }

    public Optional<GroceryOrder> findById(Long id) {
        return Optional.ofNullable(orders.get(id));
    }

    public List<GroceryOrder> findByCustomerId(Long customerId) {
        return orders.values().stream()
                .filter(order -> order.customerId().equals(customerId))
                .sorted(Comparator.comparing(GroceryOrder::id))
                .toList();
    }
}
