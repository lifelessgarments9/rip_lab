package com.example.project.repository;

import com.example.project.entity.OrderStockAllocation;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OrderStockAllocationRepository extends JpaRepository<OrderStockAllocation, Long> {

    List<OrderStockAllocation> findByOrderIdOrderById(Long orderId);

    @Query("""
            select count(a) > 0 from OrderStockAllocation a
            where a.inventory.product.id = :productId and a.order.status = com.example.project.entity.OrderStatus.CREATED
            """)
    boolean hasOutstandingStock(Long productId);
}
