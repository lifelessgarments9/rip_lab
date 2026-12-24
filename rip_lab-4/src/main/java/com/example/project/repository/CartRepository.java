package com.example.project.repository;

import com.example.project.entity.ShoppingCart;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface CartRepository extends JpaRepository<ShoppingCart, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ShoppingCart c where c.id = :id")
    Optional<ShoppingCart> lockById(Long id);

    List<ShoppingCart> findByCustomerIdOrderById(Long customerId);
}
