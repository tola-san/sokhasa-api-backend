package com.sokhasaclinic.clinicbackend.product.service;

import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.cms.model.CmsMedia;
import com.sokhasaclinic.clinicbackend.cms.repository.MediaRepository;
import com.sokhasaclinic.clinicbackend.cms.service.MediaCleanupService;
import com.sokhasaclinic.clinicbackend.cms.service.MediaService;
import com.sokhasaclinic.clinicbackend.cms.service.storage.MediaStorage;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.AdminProduct;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.AdminProductText;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.AdminProductWrite;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.ProductImageAltText;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.VersionedProduct;
import com.sokhasaclinic.clinicbackend.product.model.Product;
import com.sokhasaclinic.clinicbackend.product.model.ProductAvailability;
import com.sokhasaclinic.clinicbackend.product.model.ProductCategory;
import com.sokhasaclinic.clinicbackend.product.model.ProductStatus;
import com.sokhasaclinic.clinicbackend.product.model.ProductTranslation;
import com.sokhasaclinic.clinicbackend.product.repository.ProductCategoryRepository;
import com.sokhasaclinic.clinicbackend.product.repository.ProductRepository;
import com.sokhasaclinic.clinicbackend.product.repository.ProductTranslationRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * Admin editing of products (PR-01 to PR-13, PR-19). A product starts as a DRAFT and may be saved
 * incomplete; it becomes ACTIVE only with every PR-05 field, and an ACTIVE product cannot be left
 * incomplete (PR-06). Images follow the service image rules (PR-11).
 */
@Service
public class ProductAdminService {

    private static final BigDecimal PRICE_MIN = new BigDecimal("0.01");
    private static final BigDecimal PRICE_MAX = new BigDecimal("100000.00");

    private final ProductRepository products;
    private final ProductTranslationRepository texts;
    private final ProductCategoryRepository categories;
    private final MediaRepository mediaRepository;
    private final MediaStorage mediaStorage;
    private final MediaService mediaService;
    private final MediaCleanupService mediaCleanupService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    @Autowired
    public ProductAdminService(ProductRepository products, ProductTranslationRepository texts,
            ProductCategoryRepository categories, MediaRepository mediaRepository, MediaStorage mediaStorage,
            MediaService mediaService, MediaCleanupService mediaCleanupService,
            TransactionTemplate transactionTemplate) {
        this(products, texts, categories, mediaRepository, mediaStorage, mediaService, mediaCleanupService,
                transactionTemplate, Clock.systemUTC());
    }

    ProductAdminService(ProductRepository products, ProductTranslationRepository texts,
            ProductCategoryRepository categories, MediaRepository mediaRepository, MediaStorage mediaStorage,
            MediaService mediaService, MediaCleanupService mediaCleanupService,
            TransactionTemplate transactionTemplate, Clock clock) {
        this.products = products;
        this.texts = texts;
        this.categories = categories;
        this.mediaRepository = mediaRepository;
        this.mediaStorage = mediaStorage;
        this.mediaService = mediaService;
        this.mediaCleanupService = mediaCleanupService;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /** Every product, or those of one status, in PR-17 order with English names. */
    @Transactional(readOnly = true)
    public List<AdminProduct> listProducts(String status) {
        List<Product> all = status == null
                ? products.findAllWithCategory()
                : products.findByStatusWithCategory(status(status));
        if (all.isEmpty()) {
            return List.of();
        }
        Map<UUID, Map<Language, ProductTranslation>> byProduct = textsOf(all.stream().map(Product::getId).toList());
        Map<UUID, CmsMedia> images = images(all);
        return all.stream()
                .sorted(order(byProduct))
                .map(p -> toResponse(p, byProduct.getOrDefault(p.getId(), Map.of()), imageOf(images, p)))
                .toList();
    }

    @Transactional(readOnly = true)
    public VersionedProduct getProduct(String id) {
        Product product = products.findWithCategory(ProductRules.id(id, ProductProblems::productNotFound))
                .orElseThrow(ProductProblems::productNotFound);
        return versioned(product, savedTexts(product.getId()));
    }

    /** PR-03, PR-04: a new DRAFT with 0 to 3 languages. Images are added afterwards (PR-11). */
    @Transactional
    public VersionedProduct createProduct(AdminProductWrite write, String actorName) {
        if (write == null) {
            throw CmsException.invalid("A body is required.");
        }
        String slug = ProductRules.slug(write.slug());
        Product.Fields fields = fields(write, null);
        Map<Language, AdminProductText> sent = cleanTexts(write.translations());
        if (sent.values().stream().anyMatch(text -> text.imageAltText() != null)) {
            throw CmsException.invalidField("imageAltText", "Add alt text with the image, after creating the product.");
        }
        if (products.existsBySlug(slug)) {
            throw ProductProblems.productSlugTaken();
        }
        Product created;
        try {
            created = products.saveAndFlush(Product.create(slug, fields, actorName, Instant.now(clock)));
        } catch (DataIntegrityViolationException e) {
            // Another request took the slug between the check and the insert.
            throw ProductProblems.productSlugTaken();
        }
        Map<Language, ProductTranslation> saved = new EnumMap<>(Language.class);
        saveTexts(created.getId(), sent, saved);
        return versioned(created, saved);
    }

    /**
     * Replaces the product-level values; languages not sent keep their text. The slug cannot change.
     * An ACTIVE product must stay complete (PR-06).
     */
    @Transactional
    public VersionedProduct updateProduct(String id, String ifMatch, AdminProductWrite write, String actorName) {
        Product product = loadForUpdate(id, ifMatch);
        if (write == null) {
            throw CmsException.invalid("A body is required.");
        }
        if (write.slug() != null) {
            throw CmsException.invalidField("slug", "A product's slug cannot be changed.");
        }
        Product.Fields fields = fields(write, product);
        Map<Language, AdminProductText> sent = cleanTexts(write.translations());
        if (product.getImageMediaId() == null && sent.values().stream().anyMatch(t -> t.imageAltText() != null)) {
            throw CmsException.invalidField("imageAltText", "imageAltText cannot be set until the product has an image.");
        }
        Map<Language, ProductTranslation> saved = savedTexts(product.getId());
        product.update(fields, actorName, Instant.now(clock));
        saveTexts(product.getId(), sent, saved);
        if (product.getStatus() == ProductStatus.ACTIVE) {
            requireComplete(product, saved);
        }
        products.saveAndFlush(product);
        return versioned(product, saved);
    }

    /** PR-03, PR-05: DRAFT or ARCHIVED becomes ACTIVE when complete. */
    @Transactional
    public VersionedProduct activate(String id, String ifMatch) {
        Product product = loadForUpdate(id, ifMatch);
        if (product.getStatus() == ProductStatus.ACTIVE) {
            throw ProductProblems.invalidTransition("ACTIVE", "ACTIVE");
        }
        Map<Language, ProductTranslation> saved = savedTexts(product.getId());
        requireComplete(product, saved);
        product.changeStatus(ProductStatus.ACTIVE, Instant.now(clock));
        products.saveAndFlush(product);
        return versioned(product, saved);
    }

    /** PR-03: DRAFT or ACTIVE becomes ARCHIVED and leaves the website. Never deleted. */
    @Transactional
    public VersionedProduct archive(String id, String ifMatch) {
        Product product = loadForUpdate(id, ifMatch);
        if (product.getStatus() == ProductStatus.ARCHIVED) {
            throw ProductProblems.invalidTransition("ARCHIVED", "ARCHIVED");
        }
        product.changeStatus(ProductStatus.ARCHIVED, Instant.now(clock));
        products.saveAndFlush(product);
        return versioned(product, savedTexts(product.getId()));
    }

    /**
     * PR-11: sets or replaces the image with alt text in every language. Unlike SI-04 a DRAFT needs
     * no text first. The file is uploaded first; the product switches to it only if the database
     * update then succeeds, and a replaced file is deleted from storage after the commit.
     */
    public VersionedProduct replaceImage(String id, String ifMatch, MultipartFile image,
            List<ProductImageAltText> altTexts) {
        long expectedVersion = ProductRules.ifMatch(ifMatch);
        UUID productId = ProductRules.id(id, ProductProblems::productNotFound);
        Map<Language, String> alts = cleanAltTexts(altTexts);
        if (image == null || image.isEmpty()) {
            throw CmsException.invalid("An image is required.");
        }
        // Fail fast before uploading; the checks run again under the row lock.
        transactionTemplate.executeWithoutResult(status -> lockAndCheck(productId, expectedVersion));

        CmsMedia uploaded = mediaService.store(image);
        ImageChange change;
        try {
            change = transactionTemplate.execute(status -> {
                Product product = lockAndCheck(productId, expectedVersion);
                Map<Language, ProductTranslation> saved = savedTexts(product.getId());
                mediaRepository.saveAndFlush(uploaded);
                UUID previousId = product.getImageMediaId();
                alts.forEach((language, alt) -> {
                    ProductTranslation row = saved.computeIfAbsent(language,
                            l -> new ProductTranslation(product.getId(), l));
                    row.changeImageAltText(alt);
                    texts.save(row);
                });
                texts.flush();
                product.changeImage(uploaded.getId(), Instant.now(clock));
                products.saveAndFlush(product);
                String replacedKey = removeMedia(previousId);
                return new ImageChange(versioned(product, saved), replacedKey);
            });
        } catch (RuntimeException failure) {
            mediaService.discard(uploaded);
            throw failure;
        }
        mediaCleanupService.complete(uploaded.getObjectKey());
        if (change.replacedKey() != null) {
            mediaService.deleteUnreferenced(change.replacedKey());
        }
        return change.product();
    }

    /**
     * Removes the image and every alt text. An ACTIVE product needs its image, so that is
     * {@code 409 PRODUCT_INCOMPLETE} (PR-11). Removing when there is none changes nothing.
     */
    public VersionedProduct removeImage(String id, String ifMatch) {
        long expectedVersion = ProductRules.ifMatch(ifMatch);
        UUID productId = ProductRules.id(id, ProductProblems::productNotFound);
        ImageChange change = transactionTemplate.execute(status -> {
            Product product = lockAndCheck(productId, expectedVersion);
            Map<Language, ProductTranslation> saved = savedTexts(product.getId());
            if (product.getImageMediaId() == null) {
                return new ImageChange(versioned(product, saved), null);
            }
            if (product.getStatus() == ProductStatus.ACTIVE) {
                throw ProductProblems.incomplete(List.of(Map.of("field", "image")));
            }
            UUID previousId = product.getImageMediaId();
            saved.values().forEach(row -> row.changeImageAltText(null));
            texts.flush();
            product.changeImage(null, Instant.now(clock));
            products.saveAndFlush(product);
            return new ImageChange(versioned(product, saved), removeMedia(previousId));
        });
        if (change.replacedKey() != null) {
            mediaService.deleteUnreferenced(change.replacedKey());
        }
        return change.product();
    }

    private record ImageChange(VersionedProduct product, String replacedKey) {
    }

    // ---- Checks -------------------------------------------------------------------------------

    /** The PR-05 fields still missing: one problem entry each, {@code languageCode} on texts. */
    static List<Map<String, Object>> missing(Product product, Map<Language, ProductTranslation> saved) {
        List<Map<String, Object>> missing = new ArrayList<>();
        if (product.getCommercialName() == null) {
            missing.add(Map.of("field", "commercialName"));
        }
        if (product.getActiveIngredients() == null) {
            missing.add(Map.of("field", "activeIngredients"));
        }
        if (product.getPriceUsd() == null) {
            missing.add(Map.of("field", "priceUsd"));
        }
        if (product.getImageMediaId() == null) {
            missing.add(Map.of("field", "image"));
        }
        for (Language language : Language.values()) {
            ProductTranslation text = saved.get(language);
            Map<String, String> values = new LinkedHashMap<>();
            values.put("name", text == null ? null : text.getName());
            values.put("summary", text == null ? null : text.getSummary());
            values.put("description", text == null ? null : text.getDescription());
            values.put("dosageForm", text == null ? null : text.getDosageForm());
            values.put("warnings", text == null ? null : text.getWarnings());
            if (product.getImageMediaId() != null) {
                values.put("imageAltText", text == null ? null : text.getImageAltText());
            }
            values.forEach((field, value) -> {
                if (value == null) {
                    missing.add(Map.of("field", "translations." + field, "languageCode", language.code()));
                }
            });
        }
        return missing;
    }

    private static void requireComplete(Product product, Map<Language, ProductTranslation> saved) {
        List<Map<String, Object>> missing = missing(product, saved);
        if (!missing.isEmpty()) {
            throw ProductProblems.incomplete(missing);
        }
    }

    private Product.Fields fields(AdminProductWrite write, Product existing) {
        if (write.categoryId() == null) {
            throw CmsException.invalidField("categoryId", "categoryId is required.");
        }
        ProductCategory category = categories.findById(write.categoryId())
                .orElseThrow(() -> CmsException.invalidField("categoryId", "Unknown categoryId."));
        BigDecimal price = write.priceUsd();
        if (price != null) {
            if (price.compareTo(PRICE_MIN) < 0 || price.compareTo(PRICE_MAX) > 0 || price.stripTrailingZeros().scale() > 2) {
                throw CmsException.invalidField("priceUsd", "priceUsd must be 0.01-100000.00 with at most two decimals.");
            }
            price = price.setScale(2);
        }
        Integer sortOrder = write.sortOrder();
        if (sortOrder != null && (sortOrder < 0 || sortOrder > 9999)) {
            throw CmsException.invalidField("sortOrder", "sortOrder must be 0-9999.");
        }
        ProductAvailability availability = ProductRules.availability(write.availability());
        if (availability == null) {
            availability = existing == null ? ProductAvailability.IN_STOCK : existing.getAvailability();
        }
        boolean prescription = write.prescriptionRequired() != null
                ? write.prescriptionRequired()
                : existing != null && existing.isPrescriptionRequired();
        return new Product.Fields(category,
                ProductRules.optional(write.commercialName(), 120, "commercialName"),
                ProductRules.optional(write.activeIngredients(), 300, "activeIngredients"),
                ProductRules.optional(write.manufacturer(), 120, "manufacturer"),
                ProductRules.optional(write.manufacturerCity(), 120, "manufacturerCity"),
                ProductRules.country(write.countryCode()),
                ProductRules.optional(write.certification(), 200, "certification"),
                prescription, availability, price, sortOrder);
    }

    /** PR-12 limits. Blank values count as absent. */
    private static Map<Language, AdminProductText> cleanTexts(List<AdminProductText> sent) {
        Map<Language, AdminProductText> cleaned = new EnumMap<>(Language.class);
        if (sent == null) {
            return cleaned;
        }
        if (sent.size() > 3) {
            throw CmsException.invalid("translations can have at most three languages.");
        }
        for (AdminProductText text : sent) {
            if (text == null) {
                throw CmsException.invalid("translations must not contain null entries.");
            }
            Language language = ProductRules.language(text.languageCode());
            if (cleaned.containsKey(language)) {
                throw CmsException.invalid("Each languageCode may appear only once.");
            }
            String prefix = "translations[" + language.code() + "].";
            cleaned.put(language, new AdminProductText(language.code(),
                    ProductRules.optional(text.name(), 200, prefix + "name"),
                    ProductRules.optional(text.tagline(), 200, prefix + "tagline"),
                    ProductRules.optional(text.summary(), 500, prefix + "summary"),
                    ProductRules.optional(text.description(), 5000, prefix + "description"),
                    ProductRules.optional(text.dosageForm(), 200, prefix + "dosageForm"),
                    ProductRules.items(text.uses(), 10, 200, prefix + "uses"),
                    ProductRules.optional(text.howToUse(), 2000, prefix + "howToUse"),
                    ProductRules.items(text.packaging(), 10, 200, prefix + "packaging"),
                    ProductRules.optional(text.warnings(), 3000, prefix + "warnings"),
                    ProductRules.optional(text.badge(), 40, prefix + "badge"),
                    ProductRules.optional(text.imageAltText(), 200, prefix + "imageAltText")));
        }
        return cleaned;
    }

    /** Exactly one alt text per language, trimmed, 1-200 characters (SI-03). */
    private static Map<Language, String> cleanAltTexts(List<ProductImageAltText> altTexts) {
        Map<Language, String> cleaned = new EnumMap<>(Language.class);
        if (altTexts != null) {
            for (ProductImageAltText alt : altTexts) {
                if (alt == null) {
                    throw CmsException.invalid("altTexts must not contain null entries.");
                }
                Language language = ProductRules.language(alt.languageCode());
                if (cleaned.containsKey(language)) {
                    throw CmsException.invalid("Each languageCode may appear only once.");
                }
                String text = ProductRules.optional(alt.imageAltText(), 200, "imageAltText");
                if (text == null) {
                    throw CmsException.invalid("altTexts[" + language.code() + "].imageAltText must be 1-200 characters.");
                }
                cleaned.put(language, text);
            }
        }
        if (cleaned.size() != Language.values().length) {
            throw CmsException.invalid("Send alt text in km, en and zh.");
        }
        return cleaned;
    }

    private void saveTexts(UUID productId, Map<Language, AdminProductText> sent,
            Map<Language, ProductTranslation> saved) {
        sent.forEach((language, text) -> {
            ProductTranslation row = saved.computeIfAbsent(language, l -> new ProductTranslation(productId, l));
            row.update(new ProductTranslation.Text(text.name(), text.tagline(), text.summary(), text.description(),
                    text.dosageForm(), text.uses(), text.howToUse(), text.packaging(), text.warnings(), text.badge()));
            if (text.imageAltText() != null) {
                row.changeImageAltText(text.imageAltText());
            }
            texts.save(row);
        });
        texts.flush();
    }

    // ---- Loading ------------------------------------------------------------------------------

    private Product loadForUpdate(String id, String ifMatch) {
        long expected = ProductRules.ifMatch(ifMatch);
        return lockAndCheck(ProductRules.id(id, ProductProblems::productNotFound), expected);
    }

    private Product lockAndCheck(UUID id, long expectedVersion) {
        Product product = products.findForUpdate(id).orElseThrow(ProductProblems::productNotFound);
        if (product.getVersion() != expectedVersion) {
            throw ProductProblems.versionMismatch();
        }
        return product;
    }

    private static ProductStatus status(String value) {
        try {
            return ProductStatus.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw CmsException.invalidField("status", "status must be DRAFT, ACTIVE or ARCHIVED.");
        }
    }

    /**
     * Deletes the media row of a replaced image and schedules its object for deletion. Must run
     * after the product stopped pointing at it. Returns the object key, or null when there was none.
     */
    private String removeMedia(UUID mediaId) {
        if (mediaId == null) {
            return null;
        }
        CmsMedia previous = mediaRepository.findById(mediaId).orElse(null);
        if (previous == null) {
            return null;
        }
        mediaRepository.delete(previous);
        mediaRepository.flush();
        mediaCleanupService.scheduleNow(previous.getObjectKey());
        return previous.getObjectKey();
    }

    private Map<Language, ProductTranslation> savedTexts(UUID productId) {
        return textsOf(List.of(productId)).getOrDefault(productId, new EnumMap<>(Language.class));
    }

    private Map<UUID, Map<Language, ProductTranslation>> textsOf(List<UUID> ids) {
        Map<UUID, Map<Language, ProductTranslation>> result = new java.util.HashMap<>();
        for (ProductTranslation row : texts.findByProductIds(ids)) {
            Language.fromCode(row.getId().getLanguageCode()).ifPresent(language -> result
                    .computeIfAbsent(row.getId().getOwnerId(), k -> new EnumMap<>(Language.class))
                    .put(language, row));
        }
        return result;
    }

    private Map<UUID, CmsMedia> images(List<Product> list) {
        Set<UUID> ids = list.stream().map(Product::getImageMediaId).filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return mediaRepository.findAllById(ids).stream().collect(Collectors.toMap(CmsMedia::getId, Function.identity()));
    }

    /** PR-17: sort order (missing last), then English name, then id. */
    private static Comparator<Product> order(Map<UUID, Map<Language, ProductTranslation>> byProduct) {
        return Comparator.<Product, Integer>comparing(Product::getSortOrder, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(p -> {
                    ProductTranslation en = byProduct.getOrDefault(p.getId(), Map.of()).get(Language.EN);
                    return en == null || en.getName() == null ? "" : en.getName();
                })
                .thenComparing(Product::getId);
    }

    private VersionedProduct versioned(Product product, Map<Language, ProductTranslation> saved) {
        CmsMedia image = product.getImageMediaId() == null ? null
                : mediaRepository.findById(product.getImageMediaId()).orElse(null);
        return new VersionedProduct(toResponse(product, saved, image), product.getVersion());
    }

    private AdminProduct toResponse(Product p, Map<Language, ProductTranslation> saved, CmsMedia image) {
        List<AdminProductText> translations = new ArrayList<>();
        for (Language language : Language.values()) {
            ProductTranslation t = saved.get(language);
            if (t != null) {
                translations.add(new AdminProductText(language.code(), t.getName(), t.getTagline(), t.getSummary(),
                        t.getDescription(), t.getDosageForm(), List.copyOf(t.getUses()), t.getHowToUse(),
                        List.copyOf(t.getPackaging()), t.getWarnings(), t.getBadge(), t.getImageAltText()));
            }
        }
        List<Map<String, Object>> missing = missing(p, saved);
        List<String> missingFields = missing.stream()
                .filter(entry -> !entry.containsKey("languageCode"))
                .map(entry -> (String) entry.get("field"))
                .toList();
        List<String> missingLanguages = new ArrayList<>();
        for (Language language : Language.values()) {
            if (missing.stream().anyMatch(entry -> language.code().equals(entry.get("languageCode")))) {
                missingLanguages.add(language.code());
            }
        }
        return new AdminProduct(p.getId(), p.getSlug(), p.getCategory().getId(), p.getStatus().name(),
                p.getCommercialName(), p.getActiveIngredients(), p.getManufacturer(), p.getManufacturerCity(),
                p.getCountryCode(), p.getCertification(), p.isPrescriptionRequired(), p.getAvailability().name(),
                p.getPriceUsd(), p.getSortOrder(), image == null ? null : mediaStorage.signedUrl(image.getObjectKey()),
                p.getVersion(), p.getUpdatedAt(), missingFields, List.copyOf(missingLanguages), translations);
    }

    /**
     * The product's image, or null. A product without a photo has a null id, and the empty
     * {@code Map.of()} returned when no product has one rejects a null key.
     */
    private static CmsMedia imageOf(Map<UUID, CmsMedia> images, Product product) {
        return product.getImageMediaId() == null ? null : images.get(product.getImageMediaId());
    }
}
