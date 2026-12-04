package com.sokhasaclinic.clinicbackend.product.service;

import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import java.util.List;
import java.util.Map;

/** Problem-details errors of the product catalogue (contract errors table, PR-01 to PR-21). */
public final class ProductProblems {

    private ProductProblems() {
    }

    public static CmsException productNotFound() {
        return new CmsException(404, "PRODUCT_NOT_FOUND", "Product not found.");
    }

    public static CmsException categoryNotFound() {
        return new CmsException(404, "PRODUCT_CATEGORY_NOT_FOUND", "Product category not found.");
    }

    public static CmsException productSlugTaken() {
        return new CmsException(409, "PRODUCT_SLUG_TAKEN", "Another product already uses this slug.",
                List.of(Map.of("field", "slug", "message", "Choose a different slug.")));
    }

    public static CmsException categorySlugTaken() {
        return new CmsException(409, "PRODUCT_CATEGORY_SLUG_TAKEN", "Another product category already uses this slug.",
                List.of(Map.of("field", "slug", "message", "Choose a different slug.")));
    }

    /** PR-14: move the products out first. {@code productCount} counts every status. */
    public static CmsException categoryNotEmpty(long productCount) {
        return new CmsException(409, "PRODUCT_CATEGORY_NOT_EMPTY",
                "Move this category's products to another category before deleting it.",
                List.of(Map.of("field", "category", "productCount", productCount)));
    }

    /** PR-06: one {@code errors} entry per missing field, with {@code languageCode} for texts. */
    public static CmsException incomplete(List<Map<String, Object>> missing) {
        return new CmsException(409, "PRODUCT_INCOMPLETE",
                "An active product needs every required field, its photo and its text in every language.", missing);
    }

    /** PR-03: activate from DRAFT or ARCHIVED; archive from DRAFT or ACTIVE. */
    public static CmsException invalidTransition(String from, String to) {
        return new CmsException(409, "INVALID_TRANSITION", "A " + from + " product cannot become " + to + ".");
    }

    public static CmsException versionMismatch() {
        return new CmsException(412, "VERSION_MISMATCH", "Reload the product before saving.");
    }

    public static CmsException categoryVersionMismatch() {
        return new CmsException(412, "VERSION_MISMATCH", "Reload the category before saving.");
    }
}
