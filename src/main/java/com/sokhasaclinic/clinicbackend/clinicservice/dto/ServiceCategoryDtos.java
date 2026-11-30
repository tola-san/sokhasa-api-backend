package com.sokhasaclinic.clinicbackend.clinicservice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Request and response bodies for the admin category routes (service catalogue management,
 * approved November 30, 2026, decisions SC-07 to SC-12).
 */
public final class ServiceCategoryDtos {

    private ServiceCategoryDtos() {
    }

    /** A category name in one language. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record CategoryName(String languageCode, String name) {
    }

    /**
     * One category. {@code serviceCount} and {@code activeServiceCount} explain why it cannot be
     * deleted (SC-09) or is not on the website (SC-10). {@code translations} is ordered km, en, zh.
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record AdminCategory(
            UUID id,
            String slug,
            int sortOrder,
            long version,
            long serviceCount,
            long activeServiceCount,
            Instant updatedAt,
            List<CategoryName> translations
    ) {
    }

    /** {@code POST /api/v1/admin/service-categories}: every language is required (SC-07). */
    public record CategoryCreate(
            String slug,
            @NotNull @Min(0) @Max(9999) Integer sortOrder,
            @Size(max = 3) List<@Valid @NotNull CategoryName> translations
    ) {
    }

    /**
     * {@code PUT /api/v1/admin/service-categories/{id}}. Languages not sent keep their saved name.
     * {@code slug} cannot be changed (SC-07): it is only read so that sending it is a 400.
     */
    public record CategoryUpdate(
            @NotNull @Min(0) @Max(9999) Integer sortOrder,
            @Size(max = 3) List<@Valid @NotNull CategoryName> translations,
            String slug
    ) {
    }

    /** A category and its version, sent as the strong ETag {@code "<version>"}. */
    public record VersionedCategory(AdminCategory data, long version) {
    }
}
