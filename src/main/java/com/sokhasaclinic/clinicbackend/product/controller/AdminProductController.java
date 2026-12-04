package com.sokhasaclinic.clinicbackend.product.controller;

import com.sokhasaclinic.clinicbackend.cms.dto.ApiResponse;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.AdminProduct;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.AdminProductWrite;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.ProductImageAltText;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.VersionedProduct;
import com.sokhasaclinic.clinicbackend.product.service.ProductAdminService;
import java.net.URI;
import java.security.Principal;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Admin product routes (PR-01 to PR-13, PR-19). {@code /api/v1/admin/**} requires the ADMIN role
 * (SecurityConfig). Every change after creation needs {@code If-Match}.
 */
@RestController
@RequestMapping("/api/v1/admin/products")
public class AdminProductController {

    private final ProductAdminService adminService;

    public AdminProductController(ProductAdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<AdminProduct>>> listProducts(
            @RequestParam(value = "status", required = false) String status) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(adminService.listProducts(status)));
    }

    /** PR-03: the new product starts as a DRAFT; it gets {@code ETag: "0"} and a Location. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AdminProduct>> createProduct(@RequestBody AdminProductWrite write,
            Principal principal) {
        VersionedProduct created = adminService.createProduct(write, StaffName.of(principal));
        return ResponseEntity.created(URI.create("/api/v1/admin/products/" + created.data().id()))
                .eTag("\"" + created.version() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(created.data()));
    }

    /** {@code id} is a String so a malformed id is a 404, not a 400. */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<AdminProduct>> getProduct(@PathVariable String id) {
        return versioned(adminService.getProduct(id));
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AdminProduct>> updateProduct(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestBody AdminProductWrite write,
            Principal principal) {
        return versioned(adminService.updateProduct(id, ifMatch, write, StaffName.of(principal)));
    }

    @PatchMapping("/{id}/activate")
    public ResponseEntity<ApiResponse<AdminProduct>> activate(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return versioned(adminService.activate(id, ifMatch));
    }

    @PatchMapping("/{id}/archive")
    public ResponseEntity<ApiResponse<AdminProduct>> archive(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return versioned(adminService.archive(id, ifMatch));
    }

    /** PR-11: multipart {@code image} and {@code altTexts} (one entry per km, en and zh). */
    @PutMapping(path = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<AdminProduct>> replaceImage(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestPart("image") MultipartFile image,
            @RequestPart("altTexts") List<ProductImageAltText> altTexts) {
        return versioned(adminService.replaceImage(id, ifMatch, image, altTexts));
    }

    @DeleteMapping("/{id}/image")
    public ResponseEntity<ApiResponse<AdminProduct>> removeImage(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return versioned(adminService.removeImage(id, ifMatch));
    }

    private static ResponseEntity<ApiResponse<AdminProduct>> versioned(VersionedProduct product) {
        return ResponseEntity.ok()
                .eTag("\"" + product.version() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(product.data()));
    }
}
