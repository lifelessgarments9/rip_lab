package com.example.project.repository;

import com.example.project.entity.CartItem;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Repository
public class CartItemRepository {

    private final Map<Long, CartItem> items = new ConcurrentHashMap<>();
    private final AtomicLong idSequence = new AtomicLong();

    public CartItem save(CartItem item) {
        long id = item.id() == null ? idSequence.incrementAndGet() : item.id();
        CartItem saved = new CartItem(id, item.cartId(), item.productId(), item.quantity());
        items.put(id, saved);
        return saved;
    }

    public Optional<CartItem> findById(Long id) {
        return Optional.ofNullable(items.get(id));
    }

    public List<CartItem> findByCartId(Long cartId) {
        return items.values().stream()
                .filter(item -> item.cartId().equals(cartId))
                .sorted(Comparator.comparing(CartItem::id))
                .toList();
    }

    public Optional<CartItem> findByCartIdAndProductId(Long cartId, Long productId) {
        return items.values().stream()
                .filter(item -> item.cartId().equals(cartId) && item.productId().equals(productId))
                .findFirst();
    }

    public void deleteById(Long id) {
        items.remove(id);
    }
}
