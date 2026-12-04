package com.sokhasaclinic.clinicbackend.product.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Request and response bodies of the product catalogue (docs/api-contract.md, "Product catalogue,
 * feedback and pickup orders", PR-01 to PR-21). Every response field is present; optional values
 * are null, never omitted. The service layer trims and checks every value (PR-12).
 */
public final class ProductDtos {

    private ProductDtos() {
    }

    /** Product text in one language. Any value may be empty on a DRAFT (PR-05). */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record AdminProductText(
            String languageCode,
            String name,
            String tagline,
            String summary,
            String description,
            String dosageForm,
            List<String> uses,
            String howToUse,
            List<String> packaging,
            String warnings,
            String badge,
            String imageAltText) {
    }

    /**
     * {@code POST /admin/products} (with {@code slug}) and {@code PUT /admin/products/{id}} (without).
     * A null {@code prescriptionRequired} or {@code availability} means false and IN_STOCK on create,
     * and keeps the saved value on update.
     */
    public record AdminProductWrite(
            String slug,
            UUID categoryId,
            String commercialName,
            String activeIngredients,
            String manufacturer,
            String manufacturerCity,
            String countryCode,
            String certification,
            Boolean prescriptionRequired,
            String availability,
            BigDecimal priceUsd,
            Integer sortOrder,
            List<AdminProductText> translations) {
    }

    /** One product with every saved language and what it still needs to become ACTIVE (PR-06). */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record AdminProduct(
            UUID id,
            String slug,
            UUID categoryId,
            String status,
            String commercialName,
            String activeIngredients,
            String manufacturer,
            String manufacturerCity,
            String countryCode,
            String certification,
            boolean prescriptionRequired,
            String availability,
            BigDecimal priceUsd,
            Integer sortOrder,
            String imageUrl,
            long version,
            Instant updatedAt,
            List<String> missingFields,
            List<String> missingLanguages,
            List<AdminProductText> translations) {
    }

    /** A product and its version, sent as the strong ETag {@code "<version>"}. */
    public record VersionedProduct(AdminProduct data, long version) {
    }

    /** One alt text of a product image (PR-11, as SI-03). */
    public record ProductImageAltText(String languageCode, String imageAltText) {
    }

    /** {@code GET /public/product-categories} (PR-15). */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PublicProductCategory(String slug, String name, long productCount) {
    }

    /** One card of {@code GET /public/products} (PR-16). */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PublicProduct(
            UUID id,
            String slug,
            String categorySlug,
            String name,
            String commercialName,
            String summary,
            String dosageForm,
            String badge,
            BigDecimal priceUsd,
            String availability,
            boolean prescriptionRequired,
            String imageUrl,
            String imageAltText) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PublicCategoryRef(String slug, String name) {
    }

    /** {@code GET /public/products/{slug}}: the card fields and the full text. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PublicProductDetail(
            UUID id,
            String slug,
            String categorySlug,
            String name,
            String commercialName,
            String summary,
            String dosageForm,
            String badge,
            BigDecimal priceUsd,
            String availability,
            boolean prescriptionRequired,
            String imageUrl,
            String imageAltText,
            PublicCategoryRef category,
            String tagline,
            String description,
            String activeIngredients,
            List<String> uses,
            String howToUse,
            List<String> packaging,
            String warnings,
            String manufacturer,
            String manufacturerCity,
            String countryCode,
            String certification) {
    }

    /** One row of {@code GET /admin/product-stock} (PR-21). Times use the clinic's offset. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ProductStockItem(
            UUID id,
            String commercialName,
            String categoryName,
            String availability,
            OffsetDateTime availabilityChangedAt,
            String availabilityChangedBy) {
    }

    /** {@code PUT /admin/product-stock/{id}}. */
    public record ProductStockWrite(String availability) {
    }
}
