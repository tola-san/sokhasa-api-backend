package com.sokhasaclinic.clinicbackend.clinicpackage.model;

import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/**
 * A priced bundle of services booked as one appointment (PK-01 to PK-13, approved December 2, 2026).
 * Text lives in {@link PackageTranslation}; included services in {@code clinic.package_service}.
 * Appointments copy {@code durationMinutes} and {@code bufferMinutes} when created (PK-03).
 */
@Entity
@Table(name = "package", schema = "clinic")
@Getter
public class ClinicPackage {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, unique = true, length = 80)
    private String slug;

    @Column(name = "price_usd", nullable = false, precision = 10, scale = 2)
    private BigDecimal priceUsd;

    @Column(name = "original_price_usd", precision = 10, scale = 2)
    private BigDecimal originalPriceUsd;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    /** Admin only; never public. */
    @Column(name = "buffer_minutes", nullable = false)
    private int bufferMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ServiceStatus status;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ClinicPackage() {
    }

    /** A new package starts {@code INACTIVE} (PK-01). Callers validate the values first. */
    public static ClinicPackage create(String slug, BigDecimal priceUsd, BigDecimal originalPriceUsd,
            int durationMinutes, int bufferMinutes, int sortOrder, Instant now) {
        ClinicPackage created = new ClinicPackage();
        created.id = UUID.randomUUID();
        created.status = ServiceStatus.INACTIVE;
        created.createdAt = now;
        created.update(slug, priceUsd, originalPriceUsd, durationMinutes, bufferMinutes, sortOrder, now);
        return created;
    }

    /** Replaces every editable field. Always moves {@code updatedAt}, so the version increases. */
    public void update(String newSlug, BigDecimal newPriceUsd, BigDecimal newOriginalPriceUsd,
            int newDurationMinutes, int newBufferMinutes, int newSortOrder, Instant now) {
        slug = newSlug;
        priceUsd = newPriceUsd;
        originalPriceUsd = newOriginalPriceUsd;
        durationMinutes = newDurationMinutes;
        bufferMinutes = newBufferMinutes;
        sortOrder = newSortOrder;
        updatedAt = now;
    }

    /** Returns false, and changes nothing, when the package already has {@code newStatus}. */
    public boolean changeStatus(ServiceStatus newStatus, Instant now) {
        if (status == newStatus) {
            return false;
        }
        status = newStatus;
        updatedAt = now;
        return true;
    }
}
