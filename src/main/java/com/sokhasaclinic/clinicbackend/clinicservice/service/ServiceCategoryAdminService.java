package com.sokhasaclinic.clinicbackend.clinicservice.service;

import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.AdminCategory;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.CategoryCreate;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.CategoryName;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.CategoryUpdate;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.VersionedCategory;
import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceCategory;
import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceCategoryTranslation;
import com.sokhasaclinic.clinicbackend.clinicservice.repository.CategoryServiceCount;
import com.sokhasaclinic.clinicbackend.clinicservice.repository.ClinicServiceRepository;
import com.sokhasaclinic.clinicbackend.clinicservice.repository.ServiceCategoryRepository;
import com.sokhasaclinic.clinicbackend.clinicservice.repository.ServiceCategoryTranslationRepository;
import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin management of service categories (service catalogue management, approved November 30,
 * 2026, decisions SC-07 to SC-12): create, rename, reorder and delete when empty. ADMIN only (SC-02,
 * enforced by SecurityConfig).
 */
@Service
public class ServiceCategoryAdminService {

    private static final int NAME_MAX = 120;

    private final ServiceCategoryRepository categories;
    private final ServiceCategoryTranslationRepository names;
    private final ClinicServiceRepository services;
    private final Clock clock;

    @Autowired
    public ServiceCategoryAdminService(ServiceCategoryRepository categories, ServiceCategoryTranslationRepository names,
            ClinicServiceRepository services) {
        this(categories, names, services, Clock.systemUTC());
    }

    ServiceCategoryAdminService(ServiceCategoryRepository categories, ServiceCategoryTranslationRepository names,
            ClinicServiceRepository services, Clock clock) {
        this.categories = categories;
        this.names = names;
        this.services = services;
        this.clock = clock;
    }

    /** Every category in SC-11 order: sortOrder, then English name, then id. */
    @Transactional(readOnly = true)
    public List<AdminCategory> listCategories() {
        List<ServiceCategory> all = categories.findAll();
        if (all.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<ServiceCategoryTranslation>> texts = names
                .findByCategoryIds(all.stream().map(ServiceCategory::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(row -> row.getId().getOwnerId()));
        Map<UUID, CategoryServiceCount> counts = counts();
        return all.stream()
                .map(category -> toResponse(category, byLanguage(texts.getOrDefault(category.getId(), List.of())),
                        counts.get(category.getId())))
                .sorted(Comparator.comparingInt(AdminCategory::sortOrder)
                        .thenComparing(ServiceCategoryAdminService::englishName)
                        .thenComparing(category -> category.id().toString()))
                .toList();
    }

    @Transactional(readOnly = true)
    public VersionedCategory getCategory(String id) {
        return versioned(categories.findById(parseId(id)).orElseThrow(CmsException::categoryNotFound));
    }

    /** SC-07: every language is required; the slug is permanent and unique (SC-12). */
    @Transactional
    public VersionedCategory createCategory(CategoryCreate create) {
        if (create == null) {
            throw CmsException.invalid("A category body is required.");
        }
        String slug = CatalogRules.slug(create.slug());
        Map<Language, String> sent = cleanNames(create.translations());
        requireAllLanguages(sent.keySet().stream().toList());
        if (categories.existsBySlug(slug)) {
            throw CmsException.categorySlugTaken();
        }

        Instant now = Instant.now(clock);
        ServiceCategory category;
        try {
            category = categories.saveAndFlush(ServiceCategory.create(slug, create.sortOrder(), now));
        } catch (DataIntegrityViolationException e) {
            // Another request took the slug between the check and the insert (SC-12).
            throw CmsException.categorySlugTaken();
        }
        UUID id = category.getId();
        Map<Language, ServiceCategoryTranslation> saved = new EnumMap<>(Language.class);
        sent.forEach((language, name) -> saved.put(language, names.save(new ServiceCategoryTranslation(id, language, name))));
        names.flush();
        return new VersionedCategory(toResponse(category, saved, null), category.getVersion());
    }

    /** Renames and reorders. Languages not sent keep their saved name; sending the slug is a 400. */
    @Transactional
    public VersionedCategory updateCategory(String id, String ifMatch, CategoryUpdate update) {
        long expectedVersion = CatalogRules.ifMatch(ifMatch);
        ServiceCategory category = loadForUpdate(id, expectedVersion);
        if (update == null) {
            throw CmsException.invalid("A category body is required.");
        }
        if (update.slug() != null) {
            throw CmsException.invalidField("slug", "A category's slug cannot be changed.");
        }
        Map<Language, String> sent = cleanNames(update.translations());
        Map<Language, ServiceCategoryTranslation> saved = savedNames(category.getId());

        List<Language> after = new ArrayList<>(saved.keySet());
        sent.keySet().stream().filter(language -> !after.contains(language)).forEach(after::add);
        requireAllLanguages(after);

        sent.forEach((language, name) -> {
            ServiceCategoryTranslation row = saved.get(language);
            if (row == null) {
                saved.put(language, names.save(new ServiceCategoryTranslation(category.getId(), language, name)));
            } else {
                row.rename(name);
            }
        });
        category.update(update.sortOrder(), Instant.now(clock));
        categories.saveAndFlush(category);
        return new VersionedCategory(toResponse(category, saved, counts().get(category.getId())), category.getVersion());
    }

    /** SC-09: only a category without services, active or inactive, can be deleted. */
    @Transactional
    public void deleteCategory(String id, String ifMatch) {
        long expectedVersion = CatalogRules.ifMatch(ifMatch);
        ServiceCategory category = loadForUpdate(id, expectedVersion);
        CategoryServiceCount count = counts().get(category.getId());
        if (count != null && count.services() > 0) {
            throw CmsException.categoryNotEmpty(count.services());
        }
        try {
            // Names go with the row (ON DELETE CASCADE).
            categories.delete(category);
            categories.flush();
        } catch (DataIntegrityViolationException e) {
            // A service was moved into the category meanwhile; the foreign key keeps it.
            throw CmsException.categoryNotEmpty(1);
        }
    }

    private ServiceCategory loadForUpdate(String id, long expectedVersion) {
        ServiceCategory category = categories.findForUpdate(parseId(id)).orElseThrow(CmsException::categoryNotFound);
        if (category.getVersion() != expectedVersion) {
            throw CmsException.categoryVersionMismatch();
        }
        return category;
    }

    /** A malformed id is a 404, as for services. */
    private static UUID parseId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw CmsException.categoryNotFound();
        }
    }

    /** Trims and checks the sent names; each language at most once, 1-120 characters (SC-07). */
    private static Map<Language, String> cleanNames(List<CategoryName> sent) {
        Map<Language, String> cleaned = new EnumMap<>(Language.class);
        if (sent == null) {
            return cleaned;
        }
        for (CategoryName text : sent) {
            Language language = Language.fromCode(text.languageCode())
                    .orElseThrow(() -> CmsException.invalid("languageCode must be one of km, en, zh."));
            if (cleaned.containsKey(language)) {
                throw CmsException.invalid("Each languageCode may appear only once.");
            }
            String name = text.name() == null ? "" : text.name().strip();
            int length = name.codePointCount(0, name.length());
            if (length < 1 || length > NAME_MAX) {
                throw CmsException.invalid("translations[" + language.code() + "].name must be 1-" + NAME_MAX + " characters.");
            }
            cleaned.put(language, name);
        }
        return cleaned;
    }

    private static void requireAllLanguages(List<Language> present) {
        List<Language> missing = new ArrayList<>();
        for (Language language : Language.values()) {
            if (!present.contains(language)) {
                missing.add(language);
            }
        }
        if (!missing.isEmpty()) {
            throw CmsException.categoryTranslationMissing(missing);
        }
    }

    private Map<UUID, CategoryServiceCount> counts() {
        return services.countByCategory().stream()
                .collect(Collectors.toMap(CategoryServiceCount::categoryId, Function.identity()));
    }

    private Map<Language, ServiceCategoryTranslation> savedNames(UUID categoryId) {
        return byLanguage(names.findByCategoryIds(List.of(categoryId)));
    }

    private static Map<Language, ServiceCategoryTranslation> byLanguage(List<ServiceCategoryTranslation> rows) {
        Map<Language, ServiceCategoryTranslation> saved = new EnumMap<>(Language.class);
        for (ServiceCategoryTranslation row : rows) {
            Language.fromCode(row.getId().getLanguageCode()).ifPresent(language -> saved.put(language, row));
        }
        return saved;
    }

    private VersionedCategory versioned(ServiceCategory category) {
        return new VersionedCategory(toResponse(category, savedNames(category.getId()), counts().get(category.getId())),
                category.getVersion());
    }

    private static AdminCategory toResponse(ServiceCategory category, Map<Language, ServiceCategoryTranslation> saved,
            CategoryServiceCount count) {
        // EnumMap iterates in declaration order: km, en, zh.
        List<CategoryName> translations = saved.entrySet().stream()
                .map(entry -> new CategoryName(entry.getKey().code(), entry.getValue().getName()))
                .toList();
        return new AdminCategory(
                category.getId(),
                category.getSlug(),
                category.getSortOrder(),
                category.getVersion(),
                count == null ? 0 : count.services(),
                count == null ? 0 : count.activeServices(),
                category.getUpdatedAt(),
                translations);
    }

    private static String englishName(AdminCategory category) {
        return category.translations().stream()
                .filter(text -> Language.EN.code().equals(text.languageCode()))
                .map(CategoryName::name)
                .findFirst()
                .orElse("");
    }
}
