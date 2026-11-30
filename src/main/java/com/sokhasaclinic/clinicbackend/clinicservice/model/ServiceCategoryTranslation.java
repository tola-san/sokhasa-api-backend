package com.sokhasaclinic.clinicbackend.clinicservice.model;

import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;

/** Category name in one language. */
@Entity
@Table(name = "service_category_translation", schema = "clinic")
@Getter
public class ServiceCategoryTranslation {

    @EmbeddedId
    @AttributeOverride(name = "ownerId", column = @Column(name = "category_id", nullable = false, updatable = false))
    private TranslationId id;

    @Column(nullable = false, length = 120)
    private String name;

    protected ServiceCategoryTranslation() {
    }

    public ServiceCategoryTranslation(UUID categoryId, Language language, String name) {
        this.id = new TranslationId(categoryId, language.code());
        this.name = name;
    }

    /** Callers trim and validate the name first. */
    public void rename(String newName) {
        name = newName;
    }
}
