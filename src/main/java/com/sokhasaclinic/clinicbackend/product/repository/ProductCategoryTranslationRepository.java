package com.sokhasaclinic.clinicbackend.product.repository;

import com.sokhasaclinic.clinicbackend.clinicservice.model.TranslationId;
import com.sokhasaclinic.clinicbackend.product.model.ProductCategoryTranslation;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductCategoryTranslationRepository extends JpaRepository<ProductCategoryTranslation, TranslationId> {

    @Query("select t from ProductCategoryTranslation t where t.id.ownerId in :ids")
    List<ProductCategoryTranslation> findByCategoryIds(@Param("ids") Collection<UUID> ids);
}
