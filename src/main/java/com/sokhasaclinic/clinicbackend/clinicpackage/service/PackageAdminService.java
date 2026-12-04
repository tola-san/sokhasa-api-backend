package com.sokhasaclinic.clinicbackend.clinicpackage.service;

import com.sokhasaclinic.clinicbackend.appointment.model.BookingPeriod;
import com.sokhasaclinic.clinicbackend.appointment.repository.BookingPeriodRepository;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.AdminPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.AdminPackageText;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.AdminPackageWrite;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.VersionedPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.model.ClinicPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.model.PackageTranslation;
import com.sokhasaclinic.clinicbackend.clinicpackage.repository.ClinicPackageRepository;
import com.sokhasaclinic.clinicbackend.clinicpackage.repository.PackageServiceLinks;
import com.sokhasaclinic.clinicbackend.clinicpackage.repository.PackageTranslationRepository;
import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceStatus;
import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin editing of packages (PK-01 to PK-13, approved December 2, 2026). A package starts
 * {@code INACTIVE}; activation needs every language and at least one active included service.
 * Images are phase 2 (PK-11), so {@code imageUrl} is always null.
 */
@Service
public class PackageAdminService {

    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    private static final Pattern ETAG = Pattern.compile("\"(0|[1-9][0-9]{0,17})\"");
    private static final int SLUG_MAX = 80;
    private static final int NAME_MAX = 120;
    private static final int SHORT_DESCRIPTION_MAX = 300;
    private static final int DESCRIPTION_MAX = 5000;
    private static final int PREPARATION_MAX = 3000;
    private static final int EXCLUSIONS_MAX = 20;
    private static final int EXCLUSION_MAX = 200;

    private final ClinicPackageRepository packages;
    private final PackageTranslationRepository translations;
    private final PackageServiceLinks links;
    private final BookingPeriodRepository periods;
    private final Clock clock;

    @Autowired
    public PackageAdminService(ClinicPackageRepository packages, PackageTranslationRepository translations,
            PackageServiceLinks links, BookingPeriodRepository periods) {
        this(packages, translations, links, periods, Clock.systemUTC());
    }

    PackageAdminService(ClinicPackageRepository packages, PackageTranslationRepository translations,
            PackageServiceLinks links, BookingPeriodRepository periods, Clock clock) {
        this.packages = packages;
        this.translations = translations;
        this.links = links;
        this.periods = periods;
        this.clock = clock;
    }

    /** Every package, active and inactive, in display order (PK-12). */
    @Transactional(readOnly = true)
    public List<AdminPackage> listPackages() {
        List<ClinicPackage> all = packages.findAllByOrderBySortOrderAscSlugAsc();
        if (all.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = all.stream().map(ClinicPackage::getId).toList();
        Map<UUID, List<PackageTranslation>> texts = translations.findByPackageIds(ids).stream()
                .collect(Collectors.groupingBy(text -> text.getId().getOwnerId()));
        Map<UUID, List<UUID>> services = links.serviceIds(ids);
        return all.stream()
                .map(p -> toResponse(p, byLanguage(texts.getOrDefault(p.getId(), List.of())),
                        services.getOrDefault(p.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public VersionedPackage getPackage(String id) {
        return versioned(packages.findById(parseId(id)).orElseThrow(CmsException::packageNotFound));
    }

    /** PK-01: a new package starts {@code INACTIVE}, with zero to three languages. */
    @Transactional
    public VersionedPackage createPackage(AdminPackageWrite write) {
        Clean clean = clean(write);
        if (packages.existsBySlug(clean.slug())) {
            throw CmsException.packageSlugTaken();
        }
        Instant now = Instant.now(clock);
        ClinicPackage created;
        try {
            created = packages.saveAndFlush(ClinicPackage.create(clean.slug(), clean.price(), clean.originalPrice(),
                    write.durationMinutes(), write.bufferMinutes(), write.sortOrder(), now));
        } catch (DataIntegrityViolationException e) {
            // Another request took the slug between the check and the insert.
            throw CmsException.packageSlugTaken();
        }
        Map<Language, PackageTranslation> saved = new EnumMap<>(Language.class);
        saveTexts(created.getId(), clean.texts(), saved);
        links.replace(created.getId(), clean.serviceIds());
        return versioned(created, saved, clean.serviceIds());
    }

    /** Replaces every field; languages not sent keep their saved text. */
    @Transactional
    public VersionedPackage updatePackage(String id, String ifMatch, AdminPackageWrite write) {
        ClinicPackage existing = loadForUpdate(id, parseIfMatch(ifMatch));
        Clean clean = clean(write);
        if (packages.existsBySlugAndIdNot(clean.slug(), existing.getId())) {
            throw CmsException.packageSlugTaken();
        }
        Map<Language, PackageTranslation> saved = savedTexts(existing.getId());
        if (existing.getStatus() == ServiceStatus.ACTIVE) {
            Set<Language> after = EnumSet.noneOf(Language.class);
            after.addAll(saved.keySet());
            after.addAll(clean.texts().keySet());
            requireAllLanguages(after);
        }
        saveTexts(existing.getId(), clean.texts(), saved);
        links.replace(existing.getId(), clean.serviceIds());
        existing.update(clean.slug(), clean.price(), clean.originalPrice(), write.durationMinutes(),
                write.bufferMinutes(), write.sortOrder(), Instant.now(clock));
        try {
            packages.saveAndFlush(existing);
        } catch (DataIntegrityViolationException e) {
            throw CmsException.packageSlugTaken();
        }
        return versioned(existing, saved, clean.serviceIds());
    }

    /**
     * Activation needs every language and at least one active included service (PK-06).
     * Deactivation hides the package; existing appointments are unchanged. Setting the current
     * status again changes nothing.
     */
    @Transactional
    public VersionedPackage changeStatus(String id, String ifMatch, ServiceStatus status) {
        ClinicPackage existing = loadForUpdate(id, parseIfMatch(ifMatch));
        Map<Language, PackageTranslation> saved = savedTexts(existing.getId());
        if (status == ServiceStatus.ACTIVE) {
            requireAllLanguages(saved.keySet());
            if (links.countActive(existing.getId()) == 0) {
                throw CmsException.packageServicesInactive();
            }
        }
        if (existing.changeStatus(status, Instant.now(clock))) {
            packages.saveAndFlush(existing);
        }
        return versioned(existing, saved, serviceIds(existing.getId()));
    }

    private record Clean(String slug, BigDecimal price, BigDecimal originalPrice, List<UUID> serviceIds,
            Map<Language, AdminPackageText> texts) {
    }

    /** Checks the body in contract order. Bean Validation has already checked the numbers. */
    private Clean clean(AdminPackageWrite write) {
        if (write == null || write.priceUsd() == null || write.durationMinutes() == null
                || write.bufferMinutes() == null || write.sortOrder() == null) {
            throw CmsException.invalid("priceUsd, durationMinutes, bufferMinutes and sortOrder are required.");
        }
        if (write.includedServiceIds() == null || write.includedServiceIds().isEmpty()
                || write.includedServiceIds().size() > 30
                || write.includedServiceIds().stream().anyMatch(java.util.Objects::isNull)) {
            throw CmsException.invalidField("includedServiceIds", "Include 1 to 30 services.");
        }
        String slug = write.slug();
        if (slug == null || slug.isEmpty() || slug.length() > SLUG_MAX || !SLUG.matcher(slug).matches()) {
            throw CmsException.invalidField("slug",
                    "slug must be 1-80 lowercase letters, digits and single hyphens, for example annual-health-check.");
        }
        BigDecimal price = write.priceUsd().setScale(2);
        BigDecimal originalPrice = write.originalPriceUsd() == null ? null : write.originalPriceUsd().setScale(2);
        if (originalPrice != null && originalPrice.compareTo(price) <= 0) {
            throw CmsException.invalidField("originalPriceUsd", "originalPriceUsd must be greater than priceUsd.");
        }
        checkFitsAPeriod(write.durationMinutes() + write.bufferMinutes());

        List<UUID> serviceIds = new ArrayList<>(new LinkedHashSet<>(write.includedServiceIds()));
        if (serviceIds.size() != write.includedServiceIds().size()) {
            throw CmsException.invalidField("includedServiceIds", "Each service can be included only once.");
        }
        if (links.countExisting(serviceIds) != serviceIds.size()) {
            throw CmsException.serviceNotFound();
        }
        return new Clean(slug, price, originalPrice, serviceIds, cleanTexts(write.translations()));
    }

    /** PK-13: the visit and its buffer must fit the shortest booking period. */
    private void checkFitsAPeriod(int totalMinutes) {
        OptionalInt shortest = periods.findAllByOrderBySortOrderAscStartTimeAsc().stream()
                .mapToInt(PackageAdminService::lengthMinutes)
                .min();
        if (shortest.isPresent() && totalMinutes > shortest.getAsInt()) {
            throw CmsException.invalidField("durationMinutes", "Duration plus buffer can be at most "
                    + shortest.getAsInt() + " minutes, the length of the shortest booking period.");
        }
    }

    private static int lengthMinutes(BookingPeriod period) {
        return (int) Duration.between(period.getStartTime(), period.getEndTime()).toMinutes();
    }

    private static Map<Language, AdminPackageText> cleanTexts(List<AdminPackageText> sent) {
        Map<Language, AdminPackageText> cleaned = new EnumMap<>(Language.class);
        if (sent == null) {
            return cleaned;
        }
        for (AdminPackageText text : sent) {
            Language language = Language.fromCode(text.languageCode())
                    .orElseThrow(() -> CmsException.invalid("languageCode must be one of km, en, zh."));
            if (cleaned.containsKey(language)) {
                throw CmsException.invalid("Each languageCode may appear only once.");
            }
            String preparation = text.preparation() == null || text.preparation().isBlank()
                    ? null
                    : required(text.preparation(), PREPARATION_MAX, "preparation", language);
            List<String> exclusions = new ArrayList<>();
            if (text.exclusions() != null) {
                if (text.exclusions().size() > EXCLUSIONS_MAX) {
                    throw CmsException.invalid("translations[" + language.code() + "].exclusions can have at most "
                            + EXCLUSIONS_MAX + " items.");
                }
                for (String item : text.exclusions()) {
                    exclusions.add(required(item, EXCLUSION_MAX, "exclusions", language));
                }
            }
            cleaned.put(language, new AdminPackageText(language.code(),
                    required(text.name(), NAME_MAX, "name", language),
                    required(text.shortDescription(), SHORT_DESCRIPTION_MAX, "shortDescription", language),
                    required(text.description(), DESCRIPTION_MAX, "description", language),
                    preparation, List.copyOf(exclusions)));
        }
        return cleaned;
    }

    private static String required(String value, int max, String field, Language language) {
        String text = value == null ? "" : value.strip();
        int length = text.codePointCount(0, text.length());
        if (length < 1 || length > max) {
            throw CmsException.invalid("translations[" + language.code() + "]." + field
                    + " must be 1-" + max + " characters.");
        }
        return text;
    }

    private void saveTexts(UUID packageId, Map<Language, AdminPackageText> sent, Map<Language, PackageTranslation> saved) {
        sent.forEach((language, text) -> {
            PackageTranslation row = saved.computeIfAbsent(language, l -> new PackageTranslation(packageId, l));
            row.update(text.name(), text.shortDescription(), text.description(), text.preparation(), text.exclusions());
            translations.save(row);
        });
        translations.flush();
    }

    private ClinicPackage loadForUpdate(String id, long expectedVersion) {
        ClinicPackage existing = packages.findForUpdate(parseId(id)).orElseThrow(CmsException::packageNotFound);
        if (existing.getVersion() != expectedVersion) {
            throw CmsException.packageVersionMismatch();
        }
        return existing;
    }

    private static UUID parseId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw CmsException.packageNotFound();
        }
    }

    private static long parseIfMatch(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw CmsException.versionRequired();
        }
        var matcher = ETAG.matcher(ifMatch.trim());
        if (!matcher.matches()) {
            throw CmsException.invalid("Invalid If-Match.");
        }
        return Long.parseLong(matcher.group(1));
    }

    private static void requireAllLanguages(Set<Language> present) {
        List<Language> missing = missing(present);
        if (!missing.isEmpty()) {
            throw CmsException.packageTranslationMissing(missing);
        }
    }

    private static List<Language> missing(Set<Language> present) {
        List<Language> missing = new ArrayList<>();
        for (Language language : Language.values()) {
            if (!present.contains(language)) {
                missing.add(language);
            }
        }
        return missing;
    }

    private List<UUID> serviceIds(UUID packageId) {
        return links.serviceIds(List.of(packageId)).getOrDefault(packageId, List.of());
    }

    private Map<Language, PackageTranslation> savedTexts(UUID packageId) {
        return byLanguage(translations.findByPackageIds(List.of(packageId)));
    }

    private static Map<Language, PackageTranslation> byLanguage(List<PackageTranslation> rows) {
        Map<Language, PackageTranslation> saved = new EnumMap<>(Language.class);
        for (PackageTranslation row : rows) {
            Language.fromCode(row.getId().getLanguageCode()).ifPresent(language -> saved.put(language, row));
        }
        return saved;
    }

    private VersionedPackage versioned(ClinicPackage p) {
        return versioned(p, savedTexts(p.getId()), serviceIds(p.getId()));
    }

    private static VersionedPackage versioned(ClinicPackage p, Map<Language, PackageTranslation> saved,
            List<UUID> serviceIds) {
        return new VersionedPackage(toResponse(p, saved, serviceIds), p.getVersion());
    }

    private static AdminPackage toResponse(ClinicPackage p, Map<Language, PackageTranslation> saved,
            List<UUID> serviceIds) {
        // EnumMap iterates in declaration order: km, en, zh.
        List<AdminPackageText> texts = saved.entrySet().stream()
                .map(entry -> new AdminPackageText(entry.getKey().code(), entry.getValue().getName(),
                        entry.getValue().getShortDescription(), entry.getValue().getDescription(),
                        entry.getValue().getPreparation(), List.copyOf(entry.getValue().getExclusions())))
                .toList();
        return new AdminPackage(p.getId(), p.getSlug(), p.getStatus().name(), p.getPriceUsd(), p.getOriginalPriceUsd(),
                p.getDurationMinutes(), p.getBufferMinutes(), p.getSortOrder(), List.copyOf(serviceIds), null,
                p.getUpdatedAt(), p.getVersion(), texts, missing(saved.keySet()).stream().map(Language::code).toList());
    }
}
