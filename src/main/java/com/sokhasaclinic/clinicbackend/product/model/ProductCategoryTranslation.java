package com.sokhasaclinic.clinicbackend.product.model;

import com.sokhasaclinic.clinicbackend.clinicservice.model.TranslationId;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;

/** A product category's name in one language (PR-14). */
@Entity
@Table(name = "product_category_translation", schema = "clinic")
@Getter
public class ProductCategoryTranslation {

    @EmbeddedId
    @AttributeOverride(name = "ownerId", column = @Column(name = "category_id", nullable = false, updatable = false))
    private TranslationId id;

    @Column(nullable = false, length = 120)
    private String name;

    protected ProductCategoryTranslation() {
    }

    public ProductCategoryTranslation(UUID categoryId, Language language, String name) {
        this.id = new TranslationId(categoryId, language.code());
        this.name = name;
    }

    public void rename(String newName) {
        name = newName;
    }
}
