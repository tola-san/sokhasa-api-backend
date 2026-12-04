package com.sokhasaclinic.clinicbackend.product.controller;

import com.sokhasaclinic.clinicbackend.cms.dto.ApiResponse;
import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.PublicProduct;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.PublicProductCategory;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.PublicProductDetail;
import com.sokhasaclinic.clinicbackend.product.service.ProductCatalogService;
import java.time.Duration;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public product catalogue (PR-15 to PR-18). {@code lang} is required, with no fallback. Responses
 * may be cached for 60 seconds; image URLs are signed for five minutes.
 */
@RestController
@RequestMapping("/api/v1/public")
public class PublicProductController {

    private static final CacheControl CACHE = CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic();

    private final ProductCatalogService catalog;

    public PublicProductController(ProductCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/product-categories")
    public ResponseEntity<ApiResponse<List<PublicProductCategory>>> listCategories(@RequestParam("lang") String lang) {
        Language language = language(lang);
        return ok(language, catalog.listCategories(language));
    }

    @GetMapping("/products")
    public ResponseEntity<ApiResponse<List<PublicProduct>>> listProducts(@RequestParam("lang") String lang) {
        Language language = language(lang);
        return ok(language, catalog.listProducts(language));
    }

    @GetMapping("/products/{slug}")
    public ResponseEntity<ApiResponse<PublicProductDetail>> getProduct(@PathVariable String slug,
            @RequestParam("lang") String lang) {
        Language language = language(lang);
        return ok(language, catalog.detail(slug, language));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(Language language, T body) {
        return ResponseEntity.ok()
                .cacheControl(CACHE)
                .header(HttpHeaders.CONTENT_LANGUAGE, language.code())
                .body(new ApiResponse<>(body));
    }

    private static Language language(String lang) {
        return Language.fromCode(lang).orElseThrow(() -> CmsException.invalid("lang must be one of km, en, zh."));
    }
}
