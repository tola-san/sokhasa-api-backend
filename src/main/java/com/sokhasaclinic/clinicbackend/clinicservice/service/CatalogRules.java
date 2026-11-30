package com.sokhasaclinic.clinicbackend.clinicservice.service;

import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import java.util.regex.Pattern;

/** Input rules shared by service creation and category management (SC-04, SC-07, SC-08). */
final class CatalogRules {

    /** Lowercase letters, digits and single hyphens (SC-04). */
    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    private static final int SLUG_MIN = 3;
    private static final int SLUG_MAX = 100;
    private static final Pattern ETAG = Pattern.compile("\"(0|[1-9][0-9]{0,17})\"");

    private CatalogRules() {
    }

    /** A valid, permanent slug. Not trimmed or lower-cased: the admin sees exactly what is saved. */
    static String slug(String value) {
        if (value == null || value.length() < SLUG_MIN || value.length() > SLUG_MAX || !SLUG.matcher(value).matches()) {
            throw CmsException.invalidField("slug",
                    "slug must be 3-100 lowercase letters, digits and single hyphens, for example internal-medicine.");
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
}
