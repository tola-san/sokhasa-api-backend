package com.sokhasaclinic.clinicbackend.clinicpackage.repository;

import com.sokhasaclinic.clinicbackend.clinicpackage.model.ClinicPackage;
import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Packages, in display order (PK-12): sort order, then slug. */
public interface ClinicPackageRepository extends JpaRepository<ClinicPackage, UUID> {

    List<ClinicPackage> findAllByOrderBySortOrderAscSlugAsc();

    List<ClinicPackage> findByStatusOrderBySortOrderAscSlugAsc(ServiceStatus status);

    Optional<ClinicPackage> findBySlug(String slug);

    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, UUID id);

    /** Locks the row for an edit, so two admins saving at once are serialised (the second gets 412). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ClinicPackage p where p.id = :id")
    Optional<ClinicPackage> findForUpdate(@Param("id") UUID id);
}
