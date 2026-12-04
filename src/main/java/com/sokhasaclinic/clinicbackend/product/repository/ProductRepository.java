package com.sokhasaclinic.clinicbackend.product.repository;

import com.sokhasaclinic.clinicbackend.product.model.Product;
import com.sokhasaclinic.clinicbackend.product.model.ProductStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Products of the catalogue (PR-01 to PR-21). Display order is applied by the services (PR-17). */
public interface ProductRepository extends JpaRepository<Product, UUID> {

    @Query("select p from Product p join fetch p.category")
    List<Product> findAllWithCategory();

    @Query("select p from Product p join fetch p.category where p.status = :status")
    List<Product> findByStatusWithCategory(@Param("status") ProductStatus status);

    @Query("select p from Product p join fetch p.category where p.id = :id")
    Optional<Product> findWithCategory(@Param("id") UUID id);

    @Query("select p from Product p join fetch p.category where p.slug = :slug and p.status = :status")
    Optional<Product> findBySlugAndStatus(@Param("slug") String slug, @Param("status") ProductStatus status);

    boolean existsBySlug(String slug);

    /** Locks the row for an edit, so two staff saving at once are serialised (the second gets 412). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p join fetch p.category where p.id = :id")
    Optional<Product> findForUpdate(@Param("id") UUID id);

    /** Per category: how many products it has, and how many are ACTIVE (PR-14, PR-15). */
    @Query("""
            select new com.sokhasaclinic.clinicbackend.product.repository.CategoryProductCount(
                p.category.id, count(p),
                sum(case when p.status = com.sokhasaclinic.clinicbackend.product.model.ProductStatus.ACTIVE
                    then 1 else 0 end))
            from Product p
            group by p.category.id
            """)
    List<CategoryProductCount> countByCategory();

    long countByCategoryId(UUID categoryId);
}
