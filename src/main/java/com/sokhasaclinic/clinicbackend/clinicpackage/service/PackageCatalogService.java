package com.sokhasaclinic.clinicbackend.clinicpackage.service;

import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.PublicIncludedService;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.PublicPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.PublicPackageDetail;
import com.sokhasaclinic.clinicbackend.clinicpackage.model.ClinicPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.model.PackageTranslation;
import com.sokhasaclinic.clinicbackend.clinicpackage.repository.ClinicPackageRepository;
import com.sokhasaclinic.clinicbackend.clinicpackage.repository.PackageServiceLinks;
import com.sokhasaclinic.clinicbackend.clinicpackage.repository.PackageServiceLinks.IncludedService;
import com.sokhasaclinic.clinicbackend.clinicpackage.repository.PackageTranslationRepository;
import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceStatus;
import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public packages in one language (PK-06): {@code ACTIVE} packages that have text in the language and
 * at least one active included service. Never falls back to another language (I18N-02).
 */
@Service
@Transactional(readOnly = true)
public class PackageCatalogService {

    private final ClinicPackageRepository packages;
    private final PackageTranslationRepository translations;
    private final PackageServiceLinks links;

    public PackageCatalogService(ClinicPackageRepository packages, PackageTranslationRepository translations,
            PackageServiceLinks links) {
        this.packages = packages;
        this.translations = translations;
        this.links = links;
    }

    /** Every public package, in display order (PK-12). An empty catalogue is an empty list. */
    public List<PublicPackage> listPublic(Language language) {
        return views(packages.findByStatusOrderBySortOrderAscSlugAsc(ServiceStatus.ACTIVE), language).stream()
                .map(PackageCatalogService::card)
                .toList();
    }

    /** One public package by slug, or {@code 404 PACKAGE_NOT_FOUND}. */
    public PublicPackageDetail detail(String slug, Language language) {
        ClinicPackage found = packages.findBySlug(slug)
                .filter(p -> p.getStatus() == ServiceStatus.ACTIVE)
                .orElseThrow(CmsException::packageNotFound);
        View view = views(List.of(found), language).stream().findFirst().orElseThrow(CmsException::packageNotFound);
        PackageTranslation text = view.text();
        return new PublicPackageDetail(found.getId(), found.getSlug(), text.getName(), text.getShortDescription(),
                text.getDescription(), text.getPreparation(), found.getPriceUsd(), found.getOriginalPriceUsd(),
                found.getDurationMinutes(), null, null, slugs(view.services()),
                view.services().stream()
                        .map(s -> new PublicIncludedService(s.slug(), s.name(), s.shortDescription()))
                        .toList(),
                List.copyOf(text.getExclusions()));
    }

    /**
     * A package a guest can book (PK-07): active, with at least one active included service.
     * Empty for an unknown, inactive or empty package.
     */
    public Optional<ClinicPackage> findBookable(UUID packageId) {
        return Optional.ofNullable(packageId)
                .flatMap(packages::findById)
                .filter(p -> p.getStatus() == ServiceStatus.ACTIVE)
                .filter(p -> links.countActive(p.getId()) > 0);
    }

    private record View(ClinicPackage pkg, PackageTranslation text, List<IncludedService> services) {
    }

    /** One read for the text and one for the services of every package on the page. */
    private List<View> views(List<ClinicPackage> candidates, Language language) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = candidates.stream().map(ClinicPackage::getId).toList();
        Map<UUID, PackageTranslation> texts = translations.findByPackageIds(ids).stream()
                .filter(t -> language.code().equals(t.getId().getLanguageCode()))
                .collect(Collectors.toMap(t -> t.getId().getOwnerId(), Function.identity()));
        Map<UUID, List<IncludedService>> services = links.activeServices(ids, language.code()).stream()
                .collect(Collectors.groupingBy(IncludedService::packageId));
        return candidates.stream()
                .filter(p -> texts.containsKey(p.getId()) && services.containsKey(p.getId()))
                .map(p -> new View(p, texts.get(p.getId()), services.get(p.getId())))
                .toList();
    }

    private static PublicPackage card(View view) {
        ClinicPackage p = view.pkg();
        return new PublicPackage(p.getId(), p.getSlug(), view.text().getName(), view.text().getShortDescription(),
                p.getPriceUsd(), p.getOriginalPriceUsd(), p.getDurationMinutes(), null, null, slugs(view.services()));
    }

    private static List<String> slugs(List<IncludedService> services) {
        return services.stream().map(IncludedService::slug).toList();
    }
}
