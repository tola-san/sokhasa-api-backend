package com.sokhasaclinic.clinicbackend.product.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Admin product-category bodies (PR-14), shaped as the service categories (SC-07 to SC-11). */
public final class ProductCategoryDtos {

    private ProductCategoryDtos() {
    }

    public record CategoryName(String languageCode, String name) {
    }

    /** {@code POST} needs {@code slug} and all three names; {@code PUT} refuses {@code slug}. */
    public record CategoryWrite(String slug, Integer sortOrder, List<CategoryName> translations) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record AdminProductCategory(
            UUID id,
            String slug,
            int sortOrder,
            long version,
            long productCount,
            long activeProductCount,
            Instant updatedAt,
            List<CategoryName> translations) {
    }

    public record VersionedCategory(AdminProductCategory data, long version) {
    }
}
