package com.sokhasaclinic.clinicbackend.clinicservice.repository;

import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceCategory;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Service categories (service catalogue management, SC-07 to SC-12). */
public interface ServiceCategoryRepository extends JpaRepository<ServiceCategory, UUID> {

    boolean existsBySlug(String slug);

    /**
     * Locks the row for an edit or delete, so the version check and the write see the same row and
     * two admins saving at once are serialised: the second then fails the version check (412).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ServiceCategory c where c.id = :id")
    Optional<ServiceCategory> findForUpdate(@Param("id") UUID id);
}
