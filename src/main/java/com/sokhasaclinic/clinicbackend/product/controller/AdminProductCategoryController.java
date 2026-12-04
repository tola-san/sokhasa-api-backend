package com.sokhasaclinic.clinicbackend.product.controller;

import com.sokhasaclinic.clinicbackend.cms.dto.ApiResponse;
import com.sokhasaclinic.clinicbackend.product.dto.ProductCategoryDtos.AdminProductCategory;
import com.sokhasaclinic.clinicbackend.product.dto.ProductCategoryDtos.CategoryWrite;
import com.sokhasaclinic.clinicbackend.product.dto.ProductCategoryDtos.VersionedCategory;
import com.sokhasaclinic.clinicbackend.product.service.ProductCategoryAdminService;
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

/** Admin product categories (PR-14), as the service categories. ADMIN only. */
@RestController
@RequestMapping("/api/v1/admin/product-categories")
public class AdminProductCategoryController {

    private final ProductCategoryAdminService categories;

    public AdminProductCategoryController(ProductCategoryAdminService categories) {
        this.categories = categories;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<AdminProductCategory>>> listCategories() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(categories.listCategories()));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AdminProductCategory>> createCategory(@RequestBody CategoryWrite write) {
        VersionedCategory created = categories.createCategory(write);
        return ResponseEntity.created(URI.create("/api/v1/admin/product-categories/" + created.data().id()))
                .eTag("\"" + created.version() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(created.data()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<AdminProductCategory>> getCategory(@PathVariable String id) {
        return versioned(categories.getCategory(id));
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AdminProductCategory>> updateCategory(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestBody CategoryWrite write) {
        return versioned(categories.updateCategory(id, ifMatch, write));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteCategory(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        categories.deleteCategory(id, ifMatch);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static ResponseEntity<ApiResponse<AdminProductCategory>> versioned(VersionedCategory category) {
        return ResponseEntity.ok()
                .eTag("\"" + category.version() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(category.data()));
    }
}
