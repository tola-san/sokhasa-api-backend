package com.sokhasaclinic.clinicbackend.clinicservice.repository;

import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceCategoryTranslation;
import com.sokhasaclinic.clinicbackend.clinicservice.model.TranslationId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Category names, one row per category and language. */
public interface ServiceCategoryTranslationRepository
        extends JpaRepository<ServiceCategoryTranslation, TranslationId> {

    /** Every language of the given categories. */
    @Query("select t from ServiceCategoryTranslation t where t.id.ownerId in :categoryIds")
    List<ServiceCategoryTranslation> findByCategoryIds(@Param("categoryIds") Collection<UUID> categoryIds);

    @Query("""
            select t from ServiceCategoryTranslation t
            where t.id.ownerId in :categoryIds and t.id.languageCode = :languageCode
            """)
    List<ServiceCategoryTranslation> findNames(
            @Param("categoryIds") Collection<UUID> categoryIds,
            @Param("languageCode") String languageCode);
}
