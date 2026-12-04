package com.sokhasaclinic.clinicbackend.product.repository;

import java.util.UUID;

/**
 * How many products a category has, in any status, and how many are ACTIVE (PR-14, PR-15). The
 * counts are boxed because JPQL {@code count} and {@code sum} return {@code Long}; use
 * {@link #products()} and {@link #activeProducts()}.
 */
public record CategoryProductCount(UUID categoryId, Long productCount, Long activeProductCount) {

    public long products() {
        return productCount == null ? 0 : productCount;
    }

    public long activeProducts() {
        return activeProductCount == null ? 0 : activeProductCount;
    }
}
