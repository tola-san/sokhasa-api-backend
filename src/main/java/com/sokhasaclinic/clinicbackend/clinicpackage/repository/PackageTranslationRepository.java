package com.sokhasaclinic.clinicbackend.clinicpackage.repository;

import com.sokhasaclinic.clinicbackend.clinicpackage.model.PackageTranslation;
import com.sokhasaclinic.clinicbackend.clinicservice.model.TranslationId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Package text, one row per package and language. */
public interface PackageTranslationRepository extends JpaRepository<PackageTranslation, TranslationId> {

    @Query("select t from PackageTranslation t where t.id.ownerId in :packageIds")
    List<PackageTranslation> findByPackageIds(@Param("packageIds") Collection<UUID> packageIds);
}
