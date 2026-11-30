package com.sokhasaclinic.clinicbackend.clinicservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/**
 * Group of clinic services, for example {@code diagnostic-imaging}. The name lives in
 * {@link ServiceCategoryTranslation}, one row per language. The admin creates, renames, reorders
 * and deletes categories (service catalogue management, SC-07 to SC-11); the slug never changes.
 */
@Entity
@Table(name = "service_category", schema = "clinic")
@Getter
public class ServiceCategory {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, unique = true, length = 100, updatable = false)
    private String slug;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    /** Sent as the strong ETag {@code "<version>"} (SC-08). */
    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ServiceCategory() {
    }

    /** A new category; callers validate the slug and order first. */
    public static ServiceCategory create(String slug, int sortOrder, Instant now) {
        ServiceCategory category = new ServiceCategory();
        category.id = UUID.randomUUID();
        category.slug = slug;
        category.sortOrder = sortOrder;
        category.createdAt = now;
        category.updatedAt = now;
        return category;
    }

    /**
     * Saves the order. Always moves {@code updatedAt}, so the row is dirty and {@code version}
     * increases even when only the names changed.
     */
    public void update(int newSortOrder, Instant now) {
        sortOrder = newSortOrder;
        updatedAt = now;
    }
}
