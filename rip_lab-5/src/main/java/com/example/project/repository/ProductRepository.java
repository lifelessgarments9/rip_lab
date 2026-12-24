package com.example.project.repository;

import com.example.project.entity.GroceryProduct;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<GroceryProduct, Long> {

    List<GroceryProduct> findByDeletedFalseOrderById();

    @Query("select p from GroceryProduct p where not p.deleted and lower(p.category) = lower(:category) order by p.id")
    List<GroceryProduct> findByCategory(String category);

    Optional<GroceryProduct> findByIdAndDeletedFalse(Long id);

    boolean existsByIdAndDeletedFalse(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from GroceryProduct p where p.id = :id and not p.deleted")
    Optional<GroceryProduct> lockActive(Long id);
}
