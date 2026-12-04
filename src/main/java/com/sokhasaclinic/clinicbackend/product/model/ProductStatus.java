package com.sokhasaclinic.clinicbackend.product.model;

/** PR-03: only ACTIVE products are public or orderable. Products are archived, never deleted. */
public enum ProductStatus {
    DRAFT,
    ACTIVE,
    ARCHIVED
}
