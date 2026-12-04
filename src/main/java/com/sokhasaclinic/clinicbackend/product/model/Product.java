package com.sokhasaclinic.clinicbackend.product.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/**
 * A product of the public catalogue (PR-01 to PR-21). Text lives in {@link ProductTranslation}.
 * A DRAFT may miss any optional value; the service checks PR-05 before it becomes ACTIVE.
 */
@Entity
@Table(name = "product", schema = "clinic")
@Getter
public class Product {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, unique = true, updatable = false, length = 100)
    private String slug;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private ProductCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ProductStatus status;

    @Column(name = "commercial_name", length = 120)
    private String commercialName;

    @Column(name = "active_ingredients", length = 300)
    private String activeIngredients;

    @Column(length = 120)
    private String manufacturer;

    @Column(name = "manufacturer_city", length = 120)
    private String manufacturerCity;

    @Column(name = "country_code", length = 2)
    private String countryCode;

    @Column(length = 200)
    private String certification;

    @Column(name = "prescription_required", nullable = false)
    private boolean prescriptionRequired;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private ProductAvailability availability;

    @Column(name = "availability_changed_at")
    private Instant availabilityChangedAt;

    @Column(name = "availability_changed_by", length = 200)
    private String availabilityChangedBy;

    @Column(name = "price_usd", precision = 10, scale = 2)
    private BigDecimal priceUsd;

    @Column(name = "sort_order")
    private Integer sortOrder;

    @Column(name = "image_media_id")
    private UUID imageMediaId;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Product() {
    }

    /** The product-level values an admin edits (PR-12). Callers validate them first. */
    public record Fields(ProductCategory category, String commercialName, String activeIngredients,
            String manufacturer, String manufacturerCity, String countryCode, String certification,
            boolean prescriptionRequired, ProductAvailability availability, BigDecimal priceUsd, Integer sortOrder) {
    }

    /** PR-03: a new product starts as a DRAFT. */
    public static Product create(String slug, Fields fields, String actorName, Instant now) {
        Product created = new Product();
        created.id = UUID.randomUUID();
        created.slug = slug;
        created.status = ProductStatus.DRAFT;
        created.availability = fields.availability();
        created.createdAt = now;
        created.update(fields, actorName, now);
        return created;
    }

    /** Replaces every product-level value. Always moves {@code updatedAt}, so the version increases. */
    public void update(Fields fields, String actorName, Instant now) {
        category = fields.category();
        commercialName = fields.commercialName();
        activeIngredients = fields.activeIngredients();
        manufacturer = fields.manufacturer();
        manufacturerCity = fields.manufacturerCity();
        countryCode = fields.countryCode();
        certification = fields.certification();
        prescriptionRequired = fields.prescriptionRequired();
        priceUsd = fields.priceUsd();
        sortOrder = fields.sortOrder();
        changeAvailability(fields.availability(), actorName, now);
        updatedAt = now;
    }

    /**
     * PR-21: sets the stock switch and records who changed it. Returns false, and changes nothing,
     * when the product already has {@code newAvailability}.
     */
    public boolean changeAvailability(ProductAvailability newAvailability, String actorName, Instant now) {
        if (availability == newAvailability) {
            return false;
        }
        availability = newAvailability;
        availabilityChangedAt = now;
        availabilityChangedBy = actorName;
        updatedAt = now;
        return true;
    }

    public void changeStatus(ProductStatus newStatus, Instant now) {
        status = newStatus;
        updatedAt = now;
    }

    /** Points the product at a new image, or at none with {@code null} (PR-11). */
    public void changeImage(UUID newImageMediaId, Instant now) {
        imageMediaId = newImageMediaId;
        updatedAt = now;
    }
}
