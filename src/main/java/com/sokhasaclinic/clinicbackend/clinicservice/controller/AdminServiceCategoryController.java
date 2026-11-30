package com.sokhasaclinic.clinicbackend.clinicservice.controller;

import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.AdminCategory;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.CategoryCreate;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.CategoryUpdate;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.VersionedCategory;
import com.sokhasaclinic.clinicbackend.clinicservice.service.ServiceCategoryAdminService;
import com.sokhasaclinic.clinicbackend.cms.dto.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin management of service categories (service catalogue management, approved November 30,
 * 2026, decisions SC-07 to SC-12). ADMIN only (SC-02, SecurityConfig). Edits and deletes need
 * {@code If-Match}; every response is {@code no-store}.
 */
@RestController
@RequestMapping("/api/v1/admin/service-categories")
public class AdminServiceCategoryController {

    private static final String BASE = "/api/v1/admin/service-categories/";

    private final ServiceCategoryAdminService categories;

    public AdminServiceCategoryController(ServiceCategoryAdminService categories) {
        this.categories = categories;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<AdminCategory>>> listCategories() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new ApiResponse<>(categories.listCategories()));
    }

    /** {@code id} is a String so a malformed id is a 404 CATEGORY_NOT_FOUND, not a 400. */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<AdminCategory>> getCategory(@PathVariable String id) {
        return versioned(categories.getCategory(id));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AdminCategory>> createCategory(@Valid @RequestBody CategoryCreate create) {
        VersionedCategory created = categories.createCategory(create);
        return ResponseEntity.created(URI.create(BASE + created.data().id()))
                .eTag("\"" + created.version() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(created.data()));
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AdminCategory>> updateCategory(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @Valid @RequestBody CategoryUpdate update) {
        return versioned(categories.updateCategory(id, ifMatch, update));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteCategory(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        categories.deleteCategory(id, ifMatch);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static ResponseEntity<ApiResponse<AdminCategory>> versioned(VersionedCategory category) {
        return ResponseEntity.ok()
                .eTag("\"" + category.version() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(category.data()));
    }
}
