package com.sokhasaclinic.clinicbackend.product.model;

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

/**
 * Product text in one language (PR-12). Any value may be empty on a DRAFT. Plain text; blank
 * lines separate paragraphs.
 */
@Entity
@Table(name = "product_translation", schema = "clinic")
@Getter
public class ProductTranslation {

    @EmbeddedId
    @AttributeOverride(name = "ownerId", column = @Column(name = "product_id", nullable = false, updatable = false))
    private TranslationId id;

    @Column(length = 200)
    private String name;

    @Column(length = 200)
    private String tagline;

    @Column(length = 500)
    private String summary;

    @Column(length = 5000)
    private String description;

    @Column(name = "dosage_form", length = 200)
    private String dosageForm;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> uses = new ArrayList<>();

    @Column(name = "how_to_use", length = 2000)
    private String howToUse;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> packaging = new ArrayList<>();

    @Column(length = 3000)
    private String warnings;

    @Column(length = 40)
    private String badge;

    @Column(name = "image_alt_text", length = 200)
    private String imageAltText;

    protected ProductTranslation() {
    }

    public ProductTranslation(UUID productId, Language language) {
        this.id = new TranslationId(productId, language.code());
    }

    /** The text values an admin edits; the image alt text is set with the image (PR-11). */
    public record Text(String name, String tagline, String summary, String description, String dosageForm,
            List<String> uses, String howToUse, List<String> packaging, String warnings, String badge) {
    }

    /** Replaces every text value. Callers trim and validate them first. */
    public void update(Text text) {
        name = text.name();
        tagline = text.tagline();
        summary = text.summary();
        description = text.description();
        dosageForm = text.dosageForm();
        uses = new ArrayList<>(text.uses());
        howToUse = text.howToUse();
        packaging = new ArrayList<>(text.packaging());
        warnings = text.warnings();
        badge = text.badge();
    }

    public void changeImageAltText(String newImageAltText) {
        imageAltText = newImageAltText;
    }

    /** PR-05: name, summary, description, pack size and warnings are all present. */
    public boolean hasRequiredText() {
        return name != null && summary != null && description != null && dosageForm != null && warnings != null;
    }
}
