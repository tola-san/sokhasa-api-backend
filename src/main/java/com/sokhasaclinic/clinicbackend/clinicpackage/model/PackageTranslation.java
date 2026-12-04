package com.sokhasaclinic.clinicbackend.clinicpackage.model;

import com.sokhasaclinic.clinicbackend.clinicservice.model.TranslationId;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Package text in one language (PK-05). Plain text; blank lines separate paragraphs. */
@Entity
@Table(name = "package_translation", schema = "clinic")
@Getter
public class PackageTranslation {

    @EmbeddedId
    @AttributeOverride(name = "ownerId", column = @Column(name = "package_id", nullable = false, updatable = false))
    private TranslationId id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "short_description", nullable = false, length = 300)
    private String shortDescription;

    @Column(nullable = false, length = 5000)
    private String description;

    @Column(length = 3000)
    private String preparation;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> exclusions = new ArrayList<>();

    protected PackageTranslation() {
    }

    public PackageTranslation(UUID packageId, Language language) {
        this.id = new TranslationId(packageId, language.code());
    }

    /** Callers trim and validate the values first. */
    public void update(String newName, String newShortDescription, String newDescription, String newPreparation,
            List<String> newExclusions) {
        name = newName;
        shortDescription = newShortDescription;
        description = newDescription;
        preparation = newPreparation;
        exclusions = new ArrayList<>(newExclusions);
    }
}
