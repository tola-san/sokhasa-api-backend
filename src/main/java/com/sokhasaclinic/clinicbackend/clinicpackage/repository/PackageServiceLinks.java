package com.sokhasaclinic.clinicbackend.clinicpackage.repository;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The services included in each package, in display order (PK-04, PK-12). Inclusion is descriptive:
 * it creates no appointments, booking windows or capacity use.
 */
@Repository
public class PackageServiceLinks {

    /** An included service as shown on the public package detail, in one language. */
    public record IncludedService(UUID packageId, String slug, String name, String shortDescription) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public PackageServiceLinks(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Every included service id (active or not) per package, in display order. */
    public Map<UUID, List<UUID>> serviceIds(Collection<UUID> packageIds) {
        Map<UUID, List<UUID>> result = new LinkedHashMap<>();
        if (packageIds.isEmpty()) {
            return result;
        }
        jdbc.query("""
                select package_id, service_id from clinic.package_service
                where package_id in (:ids)
                order by package_id, sort_order
                """, new MapSqlParameterSource("ids", packageIds), rs -> {
            result.computeIfAbsent(rs.getObject(1, UUID.class), id -> new java.util.ArrayList<>())
                    .add(rs.getObject(2, UUID.class));
        });
        return result;
    }

    /** Replaces a package's included services with {@code serviceIds}, in that order. */
    public void replace(UUID packageId, List<UUID> serviceIds) {
        jdbc.update("delete from clinic.package_service where package_id = :id", Map.of("id", packageId));
        for (int i = 0; i < serviceIds.size(); i++) {
            jdbc.update("""
                    insert into clinic.package_service (package_id, service_id, sort_order)
                    values (:packageId, :serviceId, :sortOrder)
                    """, Map.of("packageId", packageId, "serviceId", serviceIds.get(i), "sortOrder", i));
        }
    }

    /** How many of {@code serviceIds} exist, whatever their status. */
    public int countExisting(Collection<UUID> serviceIds) {
        if (serviceIds.isEmpty()) {
            return 0;
        }
        Integer count = jdbc.queryForObject("select count(*) from clinic.service where id in (:ids)",
                new MapSqlParameterSource("ids", serviceIds), Integer.class);
        return count == null ? 0 : count;
    }

    /** How many of the package's included services are {@code ACTIVE} (PK-06). */
    public int countActive(UUID packageId) {
        Integer count = jdbc.queryForObject("""
                select count(*) from clinic.package_service ps
                join clinic.service s on s.id = ps.service_id and s.status = 'ACTIVE'
                where ps.package_id = :id
                """, Map.of("id", packageId), Integer.class);
        return count == null ? 0 : count;
    }

    /**
     * The {@code ACTIVE} included services of each package that have text in {@code languageCode},
     * in display order (PK-04). Inactive services are left out.
     */
    public List<IncludedService> activeServices(Collection<UUID> packageIds, String languageCode) {
        if (packageIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                select ps.package_id, s.slug, st.name, st.short_description
                from clinic.package_service ps
                join clinic.service s on s.id = ps.service_id and s.status = 'ACTIVE'
                join clinic.service_translation st on st.service_id = s.id and st.language_code = :lang
                where ps.package_id in (:ids)
                order by ps.package_id, ps.sort_order
                """, new MapSqlParameterSource("ids", packageIds).addValue("lang", languageCode),
                (rs, row) -> new IncludedService(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getString(4)));
    }
}
