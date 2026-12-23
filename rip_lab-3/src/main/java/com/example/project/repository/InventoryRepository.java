package com.example.project.repository;

import com.example.project.entity.InventoryItem;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface InventoryRepository extends JpaRepository<InventoryItem, Long> {

    List<InventoryItem> findByProductId(Long productId);

    List<InventoryItem> findByProductDeletedFalseOrderById();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InventoryItem i where i.product.id = :productId order by i.id")
    List<InventoryItem> lockStock(Long productId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select i from InventoryItem i
            where i.product.id = :productId and lower(i.warehouse) = lower(:warehouse)
            """)
    Optional<InventoryItem> lockWarehouse(Long productId, String warehouse);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select i from InventoryItem i
            where i.id in (select a.inventory.id from OrderStockAllocation a where a.order.id = :orderId)
            order by i.product.id, i.id
            """)
    List<InventoryItem> lockOrderStock(Long orderId);
}
