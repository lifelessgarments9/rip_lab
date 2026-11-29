package com.example.project.repository;

import com.example.project.entity.GroceryProduct;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Repository
public class ProductRepository {

    private final Map<Long, GroceryProduct> products = new ConcurrentHashMap<>();
    private final AtomicLong idSequence = new AtomicLong();

    public GroceryProduct save(GroceryProduct product) {
        long id = product.id() == null ? idSequence.incrementAndGet() : product.id();
        GroceryProduct saved = new GroceryProduct(
                id,
                product.name(),
                product.description(),
                product.category(),
                product.unit(),
                product.price()
        );
        products.put(id, saved);
        return saved;
    }

    public List<GroceryProduct> findAll() {
        return products.values().stream()
                .sorted(Comparator.comparing(GroceryProduct::id))
                .toList();
    }

    public Optional<GroceryProduct> findById(Long id) {
        return Optional.ofNullable(products.get(id));
    }

    public List<GroceryProduct> findByCategory(String category) {
        return products.values().stream()
                .filter(product -> product.category().equalsIgnoreCase(category))
                .sorted(Comparator.comparing(GroceryProduct::id))
                .toList();
    }

    public void deleteById(Long id) {
        products.remove(id);
    }

    public boolean existsById(Long id) {
        return products.containsKey(id);
    }
}
