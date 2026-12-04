package com.sokhasaclinic.clinicbackend.product.repository;

import com.sokhasaclinic.clinicbackend.product.model.ProductCategory;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Product categories (PR-14). */
public interface ProductCategoryRepository extends JpaRepository<ProductCategory, UUID> {

    boolean existsBySlug(String slug);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ProductCategory c where c.id = :id")
    Optional<ProductCategory> findForUpdate(@Param("id") UUID id);
}
