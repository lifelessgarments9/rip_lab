package com.example.project.repository;

import com.example.project.entity.GroceryOrder;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface OrderRepository extends JpaRepository<GroceryOrder, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from GroceryOrder o where o.id = :id")
    Optional<GroceryOrder> lockById(Long id);

    List<GroceryOrder> findByCartCustomerIdOrderById(Long customerId);
}
