package com.sokhasaclinic.clinicbackend.product.repository;

import com.sokhasaclinic.clinicbackend.clinicservice.model.TranslationId;
import com.sokhasaclinic.clinicbackend.product.model.ProductTranslation;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductTranslationRepository extends JpaRepository<ProductTranslation, TranslationId> {

    @Query("select t from ProductTranslation t where t.id.ownerId in :ids")
    List<ProductTranslation> findByProductIds(@Param("ids") Collection<UUID> ids);
}
