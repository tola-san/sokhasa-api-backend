package com.sokhasaclinic.clinicbackend.product.service;

import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import com.sokhasaclinic.clinicbackend.common.time.ClinicTime;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.ProductStockItem;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.ProductStockWrite;
import com.sokhasaclinic.clinicbackend.product.model.Product;
import com.sokhasaclinic.clinicbackend.product.model.ProductAvailability;
import com.sokhasaclinic.clinicbackend.product.model.ProductCategoryTranslation;
import com.sokhasaclinic.clinicbackend.product.model.ProductStatus;
import com.sokhasaclinic.clinicbackend.product.model.ProductTranslation;
import com.sokhasaclinic.clinicbackend.product.repository.ProductCategoryTranslationRepository;
import com.sokhasaclinic.clinicbackend.product.repository.ProductRepository;
import com.sokhasaclinic.clinicbackend.product.repository.ProductTranslationRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * PR-21: ADMIN and RECEPTION switch an ACTIVE product in or out of stock. Nothing else changes; no
 * {@code If-Match} is needed, and setting the current value changes nothing. A change raises the
 * product's version, so an admin editor open on an older ETag gets 412 on its next save.
 */
@Service
public class ProductStockService {

    private final ProductRepository products;
    private final ProductTranslationRepository texts;
    private final ProductCategoryTranslationRepository categoryNames;
    private final Clock clock;

    @Autowired
    public ProductStockService(ProductRepository products, ProductTranslationRepository texts,
            ProductCategoryTranslationRepository categoryNames) {
        this(products, texts, categoryNames, Clock.systemUTC());
    }

    ProductStockService(ProductRepository products, ProductTranslationRepository texts,
            ProductCategoryTranslationRepository categoryNames, Clock clock) {
        this.products = products;
        this.texts = texts;
        this.categoryNames = categoryNames;
        this.clock = clock;
    }

    /** ACTIVE products, out of stock first, then by English name. {@code q} matches either name. */
    @Transactional(readOnly = true)
    public List<ProductStockItem> list(String q) {
        List<Product> active = products.findByStatusWithCategory(ProductStatus.ACTIVE);
        if (active.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> englishNames = new HashMap<>();
        for (ProductTranslation row : texts.findByProductIds(active.stream().map(Product::getId).toList())) {
            if (Language.EN.code().equals(row.getId().getLanguageCode()) && row.getName() != null) {
                englishNames.put(row.getId().getOwnerId(), row.getName());
            }
        }
        Map<UUID, String> categories = categoryNamesOf(active);
        String needle = q == null || q.isBlank() ? null : q.strip().toLowerCase(Locale.ROOT);
        return active.stream()
                .filter(p -> needle == null || contains(p.getCommercialName(), needle)
                        || contains(englishNames.get(p.getId()), needle))
                .sorted(Comparator.comparing((Product p) -> p.getAvailability() != ProductAvailability.OUT_OF_STOCK)
                        .thenComparing(p -> englishNames.getOrDefault(p.getId(), p.getCommercialName()))
                        .thenComparing(Product::getId))
                .map(p -> item(p, categories.get(p.getCategory().getId())))
                .toList();
    }

    @Transactional
    public ProductStockItem set(String id, ProductStockWrite write, String actorName) {
        if (write == null || write.availability() == null) {
            throw CmsException.invalidField("availability", "availability must be IN_STOCK or OUT_OF_STOCK.");
        }
        ProductAvailability availability = ProductRules.availability(write.availability());
        Product product = products.findForUpdate(ProductRules.id(id, ProductProblems::productNotFound))
                .filter(p -> p.getStatus() == ProductStatus.ACTIVE)
                .orElseThrow(ProductProblems::productNotFound);
        if (product.changeAvailability(availability, actorName, Instant.now(clock))) {
            products.saveAndFlush(product);
        }
        return item(product, categoryNamesOf(List.of(product)).get(product.getCategory().getId()));
    }

    private static boolean contains(String value, String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }

    private Map<UUID, String> categoryNamesOf(List<Product> list) {
        Map<UUID, String> names = new HashMap<>();
        for (ProductCategoryTranslation row : categoryNames.findByCategoryIds(
                list.stream().map(p -> p.getCategory().getId()).distinct().toList())) {
            if (Language.EN.code().equals(row.getId().getLanguageCode())) {
                names.put(row.getId().getOwnerId(), row.getName());
            }
        }
        return names;
    }

    private static ProductStockItem item(Product p, String categoryName) {
        return new ProductStockItem(p.getId(), p.getCommercialName(), categoryName, p.getAvailability().name(),
                p.getAvailabilityChangedAt() == null ? null : p.getAvailabilityChangedAt().atZone(ClinicTime.ZONE).toOffsetDateTime(),
                p.getAvailabilityChangedBy());
    }
}
