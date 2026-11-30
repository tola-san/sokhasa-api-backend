package com.sokhasaclinic.clinicbackend.clinicservice.repository;

import java.util.UUID;

/**
 * How many services a category has, and how many of them are active (SC-09, SC-10). The counts are
 * boxed because JPQL {@code count} and {@code sum} return {@code Long}; use {@link #services()} and
 * {@link #activeServices()}.
 */
public record CategoryServiceCount(UUID categoryId, Long serviceCount, Long activeServiceCount) {

    public long services() {
        return serviceCount == null ? 0 : serviceCount;
    }

    public long activeServices() {
        return activeServiceCount == null ? 0 : activeServiceCount;
    }
}
