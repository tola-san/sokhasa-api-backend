package com.sokhasaclinic.clinicbackend.clinicservice.model;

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
 * A bookable clinic service, such as a colonoscopy or a blood test package. Name, description and
 * image alt text live in {@link ClinicServiceTranslation}, one row per language. Appointments copy
 * {@code durationMinutes} and {@code bufferMinutes} when created (decision BK-07).
 */
@Entity
@Table(name = "service", schema = "clinic")
@Getter
public class ClinicService {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, unique = true, length = 100)
    private String slug;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private ServiceCategory category;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    /** Turnover time after the appointment. Admin only; never public (decision SV-07). */
    @Column(name = "buffer_minutes", nullable = false)
    private int bufferMinutes;

    @Column(name = "price_usd", precision = 10, scale = 2)
    private BigDecimal priceUsd;

    @Column(name = "original_price_usd", precision = 10, scale = 2)
    private BigDecimal originalPriceUsd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ServiceStatus status;

    @Column(name = "image_media_id")
    private UUID imageMediaId;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ClinicService() {
    }

    /**
     * A new service, always {@code INACTIVE} (SC-03): it becomes public through the activate route
     * once every language has its text. Callers validate the values first.
     */
    public static ClinicService create(String slug, ServiceCategory category, int durationMinutes,
            int bufferMinutes, BigDecimal priceUsd, BigDecimal originalPriceUsd, int sortOrder, Instant now) {
        ClinicService service = new ClinicService();
        service.id = UUID.randomUUID();
        service.slug = slug;
        service.category = category;
        service.status = ServiceStatus.INACTIVE;
        service.createdAt = now;
        service.updateDetails(durationMinutes, bufferMinutes, priceUsd, originalPriceUsd, sortOrder, now);
        return service;
    }

    /** Moves the service to another category (SC-05). Appointments and doctor links are unchanged. */
    public void changeCategory(ServiceCategory newCategory, Instant now) {
        category = newCategory;
        updatedAt = now;
    }

    /**
     * Saves the editable fields (decision SA-02). Callers validate the values first. Always moves
     * {@code updatedAt}, so the row is dirty and {@code version} increases even when only the
     * translations changed.
     */
    public void updateDetails(int newDurationMinutes, int newBufferMinutes, BigDecimal newPriceUsd,
            BigDecimal newOriginalPriceUsd, int newSortOrder, Instant now) {
        durationMinutes = newDurationMinutes;
        bufferMinutes = newBufferMinutes;
        priceUsd = newPriceUsd;
        originalPriceUsd = newOriginalPriceUsd;
        sortOrder = newSortOrder;
        updatedAt = now;
    }

    /** Points the service at a new image, or at none with {@code null} (decisions SI-03 and SI-05). */
    public void changeImage(UUID newImageMediaId, Instant now) {
        imageMediaId = newImageMediaId;
        updatedAt = now;
    }

    /** Marks a change stored outside this row, such as its doctor links (PC-06), so the version increases. */
    public void touch(Instant now) {
        updatedAt = now;
    }

    /** Returns false, and changes nothing, when the service already has {@code newStatus}. */
    public boolean changeStatus(ServiceStatus newStatus, Instant now) {
        if (status == newStatus) {
            return false;
        }
        status = newStatus;
        updatedAt = now;
        return true;
    }
}
