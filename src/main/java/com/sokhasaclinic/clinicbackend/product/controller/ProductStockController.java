package com.sokhasaclinic.clinicbackend.product.controller;

import com.sokhasaclinic.clinicbackend.cms.dto.ApiResponse;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.ProductStockItem;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.ProductStockWrite;
import com.sokhasaclinic.clinicbackend.product.service.ProductStockService;
import java.security.Principal;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** PR-21: the stock switch, for ADMIN and RECEPTION (SecurityConfig). No If-Match. */
@RestController
@RequestMapping("/api/v1/admin/product-stock")
public class ProductStockController {

    private final ProductStockService stock;

    public ProductStockController(ProductStockService stock) {
        this.stock = stock;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ProductStockItem>>> list(
            @RequestParam(value = "q", required = false) String q) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(stock.list(q)));
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<ProductStockItem>> set(@PathVariable String id,
            @RequestBody ProductStockWrite write, Principal principal) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(stock.set(id, write, StaffName.of(principal))));
    }
}
