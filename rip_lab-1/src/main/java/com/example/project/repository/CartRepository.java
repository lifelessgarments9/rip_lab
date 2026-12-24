package com.example.project.repository;

import com.example.project.entity.ShoppingCart;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Repository
public class CartRepository {

    private final Map<Long, ShoppingCart> carts = new ConcurrentHashMap<>();
    private final AtomicLong idSequence = new AtomicLong();

    public ShoppingCart save(ShoppingCart cart) {
        long id = cart.id() == null ? idSequence.incrementAndGet() : cart.id();
        ShoppingCart saved = new ShoppingCart(id, cart.customerId(), cart.createdAt(), cart.status());
        carts.put(id, saved);
        return saved;
    }

    public Optional<ShoppingCart> findById(Long id) {
        return Optional.ofNullable(carts.get(id));
    }

    public List<ShoppingCart> findByCustomerId(Long customerId) {
        return carts.values().stream()
                .filter(cart -> cart.customerId().equals(customerId))
                .sorted(Comparator.comparing(ShoppingCart::id))
                .toList();
    }
}
