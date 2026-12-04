package com.sokhasaclinic.clinicbackend.clinicpackage.controller;

import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.AdminPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.AdminPackageWrite;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.VersionedPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.service.PackageAdminService;
import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceStatus;
import com.sokhasaclinic.clinicbackend.cms.dto.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin package routes (PK-01 to PK-13). {@code /api/v1/admin/**} requires the ADMIN role
 * (SecurityConfig). Every change after creation needs {@code If-Match}.
 */
@RestController
@RequestMapping("/api/v1/admin/packages")
public class AdminPackageController {

    private final PackageAdminService adminService;

    public AdminPackageController(PackageAdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<AdminPackage>>> listPackages() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(adminService.listPackages()));
    }

    /** PK-01: the new package starts INACTIVE; it gets {@code ETag: "0"} and a Location. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AdminPackage>> createPackage(@Valid @RequestBody AdminPackageWrite write) {
        VersionedPackage created = adminService.createPackage(write);
        return ResponseEntity.created(URI.create("/api/v1/admin/packages/" + created.data().id()))
                .eTag("\"" + created.version() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(created.data()));
    }

    /** {@code id} is a String so a malformed id is a 404, not a 400. */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<AdminPackage>> getPackage(@PathVariable String id) {
        return versioned(adminService.getPackage(id));
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AdminPackage>> updatePackage(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @Valid @RequestBody AdminPackageWrite write) {
        return versioned(adminService.updatePackage(id, ifMatch, write));
    }

    @PatchMapping("/{id}/activate")
    public ResponseEntity<ApiResponse<AdminPackage>> activate(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return versioned(adminService.changeStatus(id, ifMatch, ServiceStatus.ACTIVE));
    }

    @PatchMapping("/{id}/deactivate")
    public ResponseEntity<ApiResponse<AdminPackage>> deactivate(
            @PathVariable String id,
            @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return versioned(adminService.changeStatus(id, ifMatch, ServiceStatus.INACTIVE));
    }

    private static ResponseEntity<ApiResponse<AdminPackage>> versioned(VersionedPackage pkg) {
        return ResponseEntity.ok()
                .eTag("\"" + pkg.version() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(pkg.data()));
    }
}
