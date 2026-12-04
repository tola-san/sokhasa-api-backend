package com.sokhasaclinic.clinicbackend.product.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sokhasaclinic.clinicbackend.cms.exception.CmsExceptionHandler;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.AdminProduct;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.ProductStockItem;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.PublicProduct;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.VersionedProduct;
import com.sokhasaclinic.clinicbackend.product.service.ProductAdminService;
import com.sokhasaclinic.clinicbackend.product.service.ProductCatalogService;
import com.sokhasaclinic.clinicbackend.product.service.ProductProblems;
import com.sokhasaclinic.clinicbackend.product.service.ProductStockService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** HTTP shape of the product routes (PR-15 to PR-21); rules are tested against PostgreSQL. */
class ProductControllerTests {

    private static final UUID ID = UUID.fromString("7c2e9a40-3b1f-4d8a-9e21-0f6a5c3d2b10");

    private ProductAdminService admin;
    private ProductCatalogService catalog;
    private ProductStockService stock;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        admin = mock(ProductAdminService.class);
        catalog = mock(ProductCatalogService.class);
        stock = mock(ProductStockService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AdminProductController(admin), new PublicProductController(catalog),
                        new ProductStockController(stock))
                .setControllerAdvice(new CmsExceptionHandler())
                .build();
    }

    @Test
    void publicListIsCachedForAMinuteInOneLanguage() throws Exception {
        when(catalog.listProducts(Language.KM)).thenReturn(List.of(new PublicProduct(ID, "kinal-500mg", "pain-fever",
                "គីណាល់", "Kinal® 500 mg", "Summary", "Box", null, new BigDecimal("4.50"), "IN_STOCK", false,
                "https://r2.test/x", "Box")));

        mvc.perform(get("/api/v1/public/products").param("lang", "km"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=60, public"))
                .andExpect(header().string("Content-Language", "km"))
                .andExpect(jsonPath("$.data[0].priceUsd").value(4.5))
                .andExpect(jsonPath("$.data[0].badge").value((Object) null));
    }

    @Test
    void aMissingOrUnknownLanguageIsA400() throws Exception {
        mvc.perform(get("/api/v1/public/products")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/public/products").param("lang", "KM"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("VALIDATION_ERROR"));
    }

    @Test
    void anUnknownPublicProductIsA404() throws Exception {
        when(catalog.detail("nope", Language.EN)).thenThrow(ProductProblems.productNotFound());

        mvc.perform(get("/api/v1/public/products/nope").param("lang", "en"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    void createReturns201WithLocationAndEtagZero() throws Exception {
        when(admin.createProduct(any(), isNull())).thenReturn(new VersionedProduct(body("DRAFT"), 0));

        mvc.perform(post("/api/v1/admin/products").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\":\"kinal-500mg\",\"categoryId\":\"" + ID + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/admin/products/" + ID))
                .andExpect(header().string("ETag", "\"0\""))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.missingFields[0]").value("image"));
    }

    @Test
    void incompleteActivationListsTheMissingFields() throws Exception {
        when(admin.activate(eq(ID.toString()), eq("\"2\""))).thenThrow(ProductProblems.incomplete(List.of(
                Map.of("field", "image"), Map.of("field", "translations.warnings", "languageCode", "zh"))));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/admin/products/" + ID + "/activate").header("If-Match", "\"2\""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("PRODUCT_INCOMPLETE"))
                .andExpect(jsonPath("$.errors[1].languageCode").value("zh"));
    }

    @Test
    void stockSwitchReturnsTheItem() throws Exception {
        when(stock.set(eq(ID.toString()), any(), isNull())).thenReturn(new ProductStockItem(ID, "Kinal® 500 mg",
                "Pain & fever", "OUT_OF_STOCK", null, null));

        mvc.perform(put("/api/v1/admin/product-stock/" + ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"availability\":\"OUT_OF_STOCK\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.availability").value("OUT_OF_STOCK"));
    }

    private static AdminProduct body(String status) {
        return new AdminProduct(ID, "kinal-500mg", ID, status, null, null, null, null, null, null, false, "IN_STOCK",
                null, null, null, 0, Instant.parse("2026-12-04T08:00:00Z"), List.of("image"), List.of("km", "en", "zh"),
                List.of());
    }
}
