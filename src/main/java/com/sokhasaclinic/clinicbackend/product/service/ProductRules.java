package com.sokhasaclinic.clinicbackend.product.service;

import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import com.sokhasaclinic.clinicbackend.product.model.ProductAvailability;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/** Input rules shared by the product services (PR-04, PR-12, PR-19). */
final class ProductRules {

    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    private static final Pattern ETAG = Pattern.compile("\"(0|[1-9][0-9]{0,17})\"");
    private static final Pattern COUNTRY = Pattern.compile("^[A-Z]{2}$");

    private ProductRules() {
    }

    /** PR-04, as SC-04: 3-100 lowercase letters, digits and single hyphens. Not trimmed. */
    static String slug(String value) {
        if (value == null || value.length() < 3 || value.length() > 100 || !SLUG.matcher(value).matches()) {
            throw CmsException.invalidField("slug",
                    "slug must be 3-100 lowercase letters, digits and single hyphens, for example kinal-500mg.");
        }
        return value;
    }

    /** The version in a strong ETag; 428 when missing, 400 when malformed. */
    static long ifMatch(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw CmsException.versionRequired();
        }
        var matcher = ETAG.matcher(ifMatch.trim());
        if (!matcher.matches()) {
            throw CmsException.invalid("Invalid If-Match.");
        }
        return Long.parseLong(matcher.group(1));
    }

    /** A malformed id is a 404, as for an unknown one. */
    static UUID id(String id, java.util.function.Supplier<CmsException> notFound) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw notFound.get();
        }
    }

    static Language language(String code) {
        return Language.fromCode(code).orElseThrow(() -> CmsException.invalid("languageCode must be one of km, en, zh."));
    }

    static ProductAvailability availability(String value) {
        if (value == null) {
            return null;
        }
        try {
            return ProductAvailability.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw CmsException.invalidField("availability", "availability must be IN_STOCK or OUT_OF_STOCK.");
        }
    }

    static String country(String value) {
        if (value == null) {
            return null;
        }
        if (!COUNTRY.matcher(value).matches()) {
            throw CmsException.invalidField("countryCode", "countryCode must be two upper-case letters, for example KH.");
        }
        return value;
    }

    /** Trimmed text of 1 to {@code max} characters, or null when absent or blank. */
    static String optional(String value, int max, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        if (text.codePointCount(0, text.length()) > max) {
            throw CmsException.invalidField(field, field + " must be at most " + max + " characters.");
        }
        return text;
    }

    /** 0 to {@code maxItems} items of 1 to {@code max} characters each. */
    static List<String> items(List<String> values, int maxItems, int max, String field) {
        if (values == null) {
            return List.of();
        }
        if (values.size() > maxItems) {
            throw CmsException.invalidField(field, field + " can have at most " + maxItems + " items.");
        }
        List<String> cleaned = new ArrayList<>();
        for (String value : values) {
            String text = optional(value, max, field);
            if (text == null) {
                throw CmsException.invalidField(field, field + " items must not be empty.");
            }
            cleaned.add(text);
        }
        return List.copyOf(cleaned);
    }
}
