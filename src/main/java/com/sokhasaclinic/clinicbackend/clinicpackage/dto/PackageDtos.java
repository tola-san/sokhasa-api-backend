package com.sokhasaclinic.clinicbackend.clinicpackage.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Request and response bodies of "Packages and package booking" (docs/api-contract.md, PK-01 to PK-13,
 * approved December 2, 2026). Every response field is present; optional values are null, never omitted.
 */
public final class PackageDtos {

    private PackageDtos() {
    }

    /** Package text in one language (PK-05). The service layer trims and checks the lengths. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record AdminPackageText(
            String languageCode,
            String name,
            String shortDescription,
            String description,
            String preparation,
            List<String> exclusions) {
    }

    /** {@code POST /admin/packages} and {@code PUT /admin/packages/{id}}. */
    public record AdminPackageWrite(
            String slug,
            @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal priceUsd,
            @Digits(integer = 8, fraction = 2) BigDecimal originalPriceUsd,
            @NotNull @Min(5) @Max(480) Integer durationMinutes,
            @NotNull @Min(0) @Max(60) Integer bufferMinutes,
            @NotNull @Min(0) @Max(9999) Integer sortOrder,
            @NotNull @Size(min = 1, max = 30) List<@NotNull UUID> includedServiceIds,
            @Size(max = 3) List<@Valid @NotNull AdminPackageText> translations) {
    }

    /** One package with its admin-only fields and every saved language. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record AdminPackage(
            UUID id,
            String slug,
            String status,
            BigDecimal priceUsd,
            BigDecimal originalPriceUsd,
            int durationMinutes,
            int bufferMinutes,
            int sortOrder,
            List<UUID> includedServiceIds,
            String imageUrl,
            Instant updatedAt,
            long version,
            List<AdminPackageText> translations,
            List<String> missingLanguages) {
    }

    /** A package and its version, sent as the strong ETag {@code "<version>"}. */
    public record VersionedPackage(AdminPackage data, long version) {
    }

    /** One card of {@code GET /public/packages}. No buffer, status or sort order. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PublicPackage(
            UUID id,
            String slug,
            String name,
            String shortDescription,
            BigDecimal priceUsd,
            BigDecimal originalPriceUsd,
            int durationMinutes,
            String imageUrl,
            String imageAltText,
            List<String> includedServiceSlugs) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PublicIncludedService(String slug, String name, String shortDescription) {
    }

    /** {@code GET /public/packages/{slug}}: every list field and the detail text. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PublicPackageDetail(
            UUID id,
            String slug,
            String name,
            String shortDescription,
            String description,
            String preparation,
            BigDecimal priceUsd,
            BigDecimal originalPriceUsd,
            int durationMinutes,
            String imageUrl,
            String imageAltText,
            List<String> includedServiceSlugs,
            List<PublicIncludedService> includedServices,
            List<String> exclusions) {
    }
}
