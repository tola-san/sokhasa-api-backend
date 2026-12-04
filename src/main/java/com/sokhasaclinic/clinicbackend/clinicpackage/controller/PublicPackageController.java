package com.sokhasaclinic.clinicbackend.clinicpackage.controller;

import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.PublicPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.PublicPackageDetail;
import com.sokhasaclinic.clinicbackend.clinicpackage.service.PackageCatalogService;
import com.sokhasaclinic.clinicbackend.cms.dto.ApiResponse;
import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public package list and detail (PK-06, PK-12). {@code lang} is required; responses are never cached. */
@RestController
@RequestMapping("/api/v1/public/packages")
public class PublicPackageController {

    private final PackageCatalogService catalog;

    public PublicPackageController(PackageCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<PublicPackage>>> listPackages(@RequestParam("lang") String lang) {
        Language language = language(lang);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_LANGUAGE, language.code())
                .body(new ApiResponse<>(catalog.listPublic(language)));
    }

    @GetMapping("/{slug}")
    public ResponseEntity<ApiResponse<PublicPackageDetail>> getPackage(@PathVariable String slug,
            @RequestParam("lang") String lang) {
        Language language = language(lang);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_LANGUAGE, language.code())
                .body(new ApiResponse<>(catalog.detail(slug, language)));
    }

    private static Language language(String lang) {
        return Language.fromCode(lang).orElseThrow(() -> CmsException.invalid("lang must be one of km, en, zh."));
    }
}
