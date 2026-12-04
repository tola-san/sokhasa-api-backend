package com.sokhasaclinic.clinicbackend.product.service;

import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import com.sokhasaclinic.clinicbackend.product.dto.ProductCategoryDtos.AdminProductCategory;
import com.sokhasaclinic.clinicbackend.product.dto.ProductCategoryDtos.CategoryName;
import com.sokhasaclinic.clinicbackend.product.dto.ProductCategoryDtos.CategoryWrite;
import com.sokhasaclinic.clinicbackend.product.dto.ProductCategoryDtos.VersionedCategory;
import com.sokhasaclinic.clinicbackend.product.model.ProductCategory;
import com.sokhasaclinic.clinicbackend.product.model.ProductCategoryTranslation;
import com.sokhasaclinic.clinicbackend.product.repository.CategoryProductCount;
import com.sokhasaclinic.clinicbackend.product.repository.ProductCategoryRepository;
import com.sokhasaclinic.clinicbackend.product.repository.ProductCategoryTranslationRepository;
import com.sokhasaclinic.clinicbackend.product.repository.ProductRepository;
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
 * Admin management of product categories (PR-14, PR-17): a permanent slug, an order and a name in
 * every language. A category can be deleted only when no product, in any status, belongs to it.
 */
@Service
public class ProductCategoryAdminService {

    private static final int NAME_MAX = 120;

    private final ProductCategoryRepository categories;
    private final ProductCategoryTranslationRepository names;
    private final ProductRepository products;
    private final Clock clock;

    @Autowired
    public ProductCategoryAdminService(ProductCategoryRepository categories, ProductCategoryTranslationRepository names,
            ProductRepository products) {
        this(categories, names, products, Clock.systemUTC());
    }

    ProductCategoryAdminService(ProductCategoryRepository categories, ProductCategoryTranslationRepository names,
            ProductRepository products, Clock clock) {
        this.categories = categories;
        this.names = names;
        this.products = products;
        this.clock = clock;
    }

    /** PR-17: sort order, then English name, then id. */
    @Transactional(readOnly = true)
    public List<AdminProductCategory> listCategories() {
        List<ProductCategory> all = categories.findAll();
        if (all.isEmpty()) {
            return List.of();
        }
        Map<UUID, Map<Language, String>> byCategory = namesOf(all.stream().map(ProductCategory::getId).toList());
        Map<UUID, CategoryProductCount> counts = products.countByCategory().stream()
                .collect(Collectors.toMap(CategoryProductCount::categoryId, Function.identity()));
        return all.stream()
                .sorted(Comparator.comparingInt(ProductCategory::getSortOrder)
                        .thenComparing(c -> byCategory.getOrDefault(c.getId(), Map.of()).getOrDefault(Language.EN, ""))
                        .thenComparing(ProductCategory::getId))
                .map(c -> toResponse(c, byCategory.getOrDefault(c.getId(), Map.of()), counts.get(c.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public VersionedCategory getCategory(String id) {
        ProductCategory category = categories.findById(ProductRules.id(id, ProductProblems::categoryNotFound))
                .orElseThrow(ProductProblems::categoryNotFound);
        return versioned(category);
    }

    /** PR-14: slug and all three names are required. */
    @Transactional
    public VersionedCategory createCategory(CategoryWrite write) {
        if (write == null) {
            throw CmsException.invalid("A body is required.");
        }
        String slug = ProductRules.slug(write.slug());
        int sortOrder = sortOrder(write.sortOrder());
        Map<Language, String> sent = cleanNames(write.translations());
        requireAll(sent);
        if (categories.existsBySlug(slug)) {
            throw ProductProblems.categorySlugTaken();
        }
        ProductCategory created;
        try {
            created = categories.saveAndFlush(ProductCategory.create(slug, sortOrder, Instant.now(clock)));
        } catch (DataIntegrityViolationException e) {
            throw ProductProblems.categorySlugTaken();
        }
        sent.forEach((language, name) -> names.save(new ProductCategoryTranslation(created.getId(), language, name)));
        names.flush();
        return versioned(created);
    }

    /** {@code sortOrder} is required; languages not sent keep their name; the slug never changes. */
    @Transactional
    public VersionedCategory updateCategory(String id, String ifMatch, CategoryWrite write) {
        ProductCategory category = loadForUpdate(id, ifMatch);
        if (write == null) {
            throw CmsException.invalid("A body is required.");
        }
        if (write.slug() != null) {
            throw CmsException.invalidField("slug", "A category's slug cannot be changed.");
        }
        int sortOrder = sortOrder(write.sortOrder());
        Map<Language, String> sent = cleanNames(write.translations());
        Map<Language, ProductCategoryTranslation> saved = new EnumMap<>(Language.class);
        names.findByCategoryIds(List.of(category.getId()))
                .forEach(row -> Language.fromCode(row.getId().getLanguageCode()).ifPresent(l -> saved.put(l, row)));
        sent.forEach((language, name) -> {
            ProductCategoryTranslation row = saved.get(language);
            if (row == null) {
                names.save(new ProductCategoryTranslation(category.getId(), language, name));
            } else {
                row.rename(name);
            }
        });
        names.flush();
        category.update(sortOrder, Instant.now(clock));
        categories.saveAndFlush(category);
        return versioned(category);
    }

    /** PR-14: only an empty category can be deleted. */
    @Transactional
    public void deleteCategory(String id, String ifMatch) {
        ProductCategory category = loadForUpdate(id, ifMatch);
        long count = products.countByCategoryId(category.getId());
        if (count > 0) {
            throw ProductProblems.categoryNotEmpty(count);
        }
        categories.delete(category);
        categories.flush();
    }

    private ProductCategory loadForUpdate(String id, String ifMatch) {
        long expected = ProductRules.ifMatch(ifMatch);
        ProductCategory category = categories.findForUpdate(ProductRules.id(id, ProductProblems::categoryNotFound))
                .orElseThrow(ProductProblems::categoryNotFound);
        if (category.getVersion() != expected) {
            throw ProductProblems.categoryVersionMismatch();
        }
        return category;
    }

    private static int sortOrder(Integer value) {
        if (value == null || value < 0 || value > 9999) {
            throw CmsException.invalidField("sortOrder", "sortOrder must be 0-9999.");
        }
        return value;
    }

    private static Map<Language, String> cleanNames(List<CategoryName> sent) {
        Map<Language, String> cleaned = new EnumMap<>(Language.class);
        if (sent == null) {
            return cleaned;
        }
        for (CategoryName entry : sent) {
            if (entry == null) {
                throw CmsException.invalid("translations must not contain null entries.");
            }
            Language language = ProductRules.language(entry.languageCode());
            if (cleaned.containsKey(language)) {
                throw CmsException.invalid("Each languageCode may appear only once.");
            }
            String name = ProductRules.optional(entry.name(), NAME_MAX, "name");
            if (name == null) {
                throw CmsException.invalid("translations[" + language.code() + "].name must be 1-" + NAME_MAX
                        + " characters.");
            }
            cleaned.put(language, name);
        }
        return cleaned;
    }

    private static void requireAll(Map<Language, String> sent) {
        List<Language> missing = new ArrayList<>();
        for (Language language : Language.values()) {
            if (!sent.containsKey(language)) {
                missing.add(language);
            }
        }
        if (!missing.isEmpty()) {
            throw CmsException.categoryTranslationMissing(missing);
        }
    }

    private Map<UUID, Map<Language, String>> namesOf(List<UUID> ids) {
        Map<UUID, Map<Language, String>> result = new java.util.HashMap<>();
        for (ProductCategoryTranslation row : names.findByCategoryIds(ids)) {
            Language.fromCode(row.getId().getLanguageCode()).ifPresent(language -> result
                    .computeIfAbsent(row.getId().getOwnerId(), k -> new EnumMap<>(Language.class))
                    .put(language, row.getName()));
        }
        return result;
    }

    private VersionedCategory versioned(ProductCategory category) {
        Map<Language, String> saved = namesOf(List.of(category.getId())).getOrDefault(category.getId(), Map.of());
        CategoryProductCount count = products.countByCategory().stream()
                .filter(c -> c.categoryId().equals(category.getId()))
                .findFirst().orElse(null);
        return new VersionedCategory(toResponse(category, saved, count), category.getVersion());
    }

    private static AdminProductCategory toResponse(ProductCategory category, Map<Language, String> saved,
            CategoryProductCount count) {
        List<CategoryName> translations = new ArrayList<>();
        for (Language language : Language.values()) {
            if (saved.containsKey(language)) {
                translations.add(new CategoryName(language.code(), saved.get(language)));
            }
        }
        return new AdminProductCategory(category.getId(), category.getSlug(), category.getSortOrder(),
                category.getVersion(), count == null ? 0 : count.products(), count == null ? 0 : count.activeProducts(),
                category.getUpdatedAt(), translations);
    }
}
