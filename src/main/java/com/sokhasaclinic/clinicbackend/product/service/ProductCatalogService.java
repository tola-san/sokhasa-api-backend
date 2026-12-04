package com.sokhasaclinic.clinicbackend.product.service;

import com.sokhasaclinic.clinicbackend.cms.model.CmsMedia;
import com.sokhasaclinic.clinicbackend.cms.repository.MediaRepository;
import com.sokhasaclinic.clinicbackend.cms.service.storage.MediaStorage;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.PublicCategoryRef;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.PublicProduct;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.PublicProductCategory;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.PublicProductDetail;
import com.sokhasaclinic.clinicbackend.product.model.Product;
import com.sokhasaclinic.clinicbackend.product.model.ProductCategory;
import com.sokhasaclinic.clinicbackend.product.model.ProductCategoryTranslation;
import com.sokhasaclinic.clinicbackend.product.model.ProductStatus;
import com.sokhasaclinic.clinicbackend.product.model.ProductTranslation;
import com.sokhasaclinic.clinicbackend.product.repository.ProductCategoryTranslationRepository;
import com.sokhasaclinic.clinicbackend.product.repository.ProductRepository;
import com.sokhasaclinic.clinicbackend.product.repository.ProductTranslationRepository;
import com.sokhasaclinic.clinicbackend.clinicservice.model.TranslationId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The public catalogue in one language (PR-15 to PR-18). Only ACTIVE products are shown; an
 * ACTIVE product has every required text (PR-05), so no language falls back to another.
 */
@Service
public class ProductCatalogService {

    private final ProductRepository products;
    private final ProductTranslationRepository texts;
    private final ProductCategoryTranslationRepository categoryNames;
    private final MediaRepository mediaRepository;
    private final MediaStorage mediaStorage;

    public ProductCatalogService(ProductRepository products, ProductTranslationRepository texts,
            ProductCategoryTranslationRepository categoryNames, MediaRepository mediaRepository,
            MediaStorage mediaStorage) {
        this.products = products;
        this.texts = texts;
        this.categoryNames = categoryNames;
        this.mediaRepository = mediaRepository;
        this.mediaStorage = mediaStorage;
    }

    /** PR-15: categories with at least one ACTIVE product, in PR-17 order. */
    @Transactional(readOnly = true)
    public List<PublicProductCategory> listCategories(Language language) {
        List<Product> active = products.findByStatusWithCategory(ProductStatus.ACTIVE);
        Map<ProductCategory, Long> counts = active.stream()
                .collect(Collectors.groupingBy(Product::getCategory, LinkedHashMap::new, Collectors.counting()));
        Map<UUID, String> names = categoryNames(counts.keySet().stream().map(ProductCategory::getId).toList(), language);
        return counts.entrySet().stream()
                .filter(entry -> names.containsKey(entry.getKey().getId()))
                .sorted(Comparator.<Map.Entry<ProductCategory, Long>>comparingInt(e -> e.getKey().getSortOrder())
                        .thenComparing(e -> names.get(e.getKey().getId()))
                        .thenComparing(e -> e.getKey().getId()))
                .map(e -> new PublicProductCategory(e.getKey().getSlug(), names.get(e.getKey().getId()), e.getValue()))
                .toList();
    }

    /** PR-16: every ACTIVE product as a card. */
    @Transactional(readOnly = true)
    public List<PublicProduct> listProducts(Language language) {
        List<Product> active = products.findByStatusWithCategory(ProductStatus.ACTIVE);
        if (active.isEmpty()) {
            return List.of();
        }
        Map<UUID, ProductTranslation> byProduct = texts(active.stream().map(Product::getId).toList(), language);
        Map<UUID, CmsMedia> images = images(active);
        return active.stream()
                .filter(p -> byProduct.containsKey(p.getId()))
                .sorted(Comparator.<Product, Integer>comparing(Product::getSortOrder,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(p -> byProduct.get(p.getId()).getName())
                        .thenComparing(Product::getId))
                .map(p -> card(p, byProduct.get(p.getId()), imageOf(images, p)))
                .toList();
    }

    /** An unknown slug, or a product that is not ACTIVE, is {@code 404 PRODUCT_NOT_FOUND}. */
    @Transactional(readOnly = true)
    public PublicProductDetail detail(String slug, Language language) {
        Product p = products.findBySlugAndStatus(slug, ProductStatus.ACTIVE)
                .orElseThrow(ProductProblems::productNotFound);
        ProductTranslation t = texts.findById(new TranslationId(p.getId(), language.code()))
                .orElseThrow(ProductProblems::productNotFound);
        String categoryName = categoryNames(List.of(p.getCategory().getId()), language).get(p.getCategory().getId());
        CmsMedia image = p.getImageMediaId() == null ? null : mediaRepository.findById(p.getImageMediaId()).orElse(null);
        PublicProduct card = card(p, t, image);
        return new PublicProductDetail(card.id(), card.slug(), card.categorySlug(), card.name(), card.commercialName(),
                card.summary(), card.dosageForm(), card.badge(), card.priceUsd(), card.availability(),
                card.prescriptionRequired(), card.imageUrl(), card.imageAltText(),
                new PublicCategoryRef(p.getCategory().getSlug(), categoryName), t.getTagline(), t.getDescription(),
                p.getActiveIngredients(), List.copyOf(t.getUses()), t.getHowToUse(), List.copyOf(t.getPackaging()),
                t.getWarnings(), p.getManufacturer(), p.getManufacturerCity(), p.getCountryCode(), p.getCertification());
    }

    private PublicProduct card(Product p, ProductTranslation t, CmsMedia image) {
        return new PublicProduct(p.getId(), p.getSlug(), p.getCategory().getSlug(), t.getName(), p.getCommercialName(),
                t.getSummary(), t.getDosageForm(), t.getBadge(), p.getPriceUsd(), p.getAvailability().name(),
                p.isPrescriptionRequired(), image == null ? null : mediaStorage.signedUrl(image.getObjectKey()),
                image == null ? null : t.getImageAltText());
    }

    private Map<UUID, ProductTranslation> texts(List<UUID> ids, Language language) {
        return texts.findByProductIds(ids).stream()
                .filter(row -> row.getId().getLanguageCode().equals(language.code()) && row.hasRequiredText())
                .collect(Collectors.toMap(row -> row.getId().getOwnerId(), Function.identity()));
    }

    private Map<UUID, String> categoryNames(List<UUID> ids, Language language) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        for (ProductCategoryTranslation row : categoryNames.findByCategoryIds(ids)) {
            if (row.getId().getLanguageCode().equals(language.code())) {
                names.put(row.getId().getOwnerId(), row.getName());
            }
        }
        return names;
    }

    private Map<UUID, CmsMedia> images(List<Product> list) {
        Set<UUID> ids = list.stream().map(Product::getImageMediaId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return mediaRepository.findAllById(ids).stream().collect(Collectors.toMap(CmsMedia::getId, Function.identity()));
    }

    /**
     * The product's image, or null. A product without a photo has a null id, and the empty
     * {@code Map.of()} returned when no product has one rejects a null key.
     */
    private static CmsMedia imageOf(Map<UUID, CmsMedia> images, Product product) {
        return product.getImageMediaId() == null ? null : images.get(product.getImageMediaId());
    }
}
