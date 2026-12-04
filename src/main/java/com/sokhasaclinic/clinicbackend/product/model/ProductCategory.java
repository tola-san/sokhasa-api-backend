package com.sokhasaclinic.clinicbackend.product.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/** A product category (PR-14). Names live in {@link ProductCategoryTranslation}. */
@Entity
@Table(name = "product_category", schema = "clinic")
@Getter
public class ProductCategory {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, unique = true, updatable = false, length = 100)
    private String slug;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ProductCategory() {
    }

    public static ProductCategory create(String slug, int sortOrder, Instant now) {
        ProductCategory created = new ProductCategory();
        created.id = UUID.randomUUID();
        created.slug = slug;
        created.sortOrder = sortOrder;
        created.createdAt = now;
        created.updatedAt = now;
        return created;
    }

    /** Always moves {@code updatedAt}, so the version increases even when only a name changed. */
    public void update(int newSortOrder, Instant now) {
        sortOrder = newSortOrder;
        updatedAt = now;
    }
}
