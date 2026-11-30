package com.sokhasaclinic.clinicbackend.clinicservice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.AdminCategory;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.CategoryName;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.VersionedCategory;
import com.sokhasaclinic.clinicbackend.clinicservice.service.ServiceCategoryAdminService;
import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.cms.exception.CmsExceptionHandler;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** HTTP shape of the category routes (SC-07 to SC-12); rules are tested against PostgreSQL. */
class AdminServiceCategoryControllerTests {

    private static final String ID = "5b0e8f0e-7c1d-4b1e-9a43-1d2f0f6d1a01";
    private static final String CATEGORIES = "/api/v1/admin/service-categories";
    private static final String NAMES = """
            [{"languageCode":"km","name":"មន្ទីរពិសោធន៍"},{"languageCode":"en","name":"Laboratory"},
             {"languageCode":"zh","name":"检验"}]""";

    private ServiceCategoryAdminService categories;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        categories = mock(ServiceCategoryAdminService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AdminServiceCategoryController(categories))
                .setControllerAdvice(new CmsExceptionHandler())
                .build();
    }

    @Test
    void listReturnsCountsWithoutCaching() throws Exception {
        when(categories.listCategories()).thenReturn(List.of(body(2)));

        mvc.perform(get(CATEGORIES))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data[0].slug").value("laboratory-genetic-testing"))
                .andExpect(jsonPath("$.data[0].serviceCount").value(3))
                .andExpect(jsonPath("$.data[0].activeServiceCount").value(2))
                .andExpect(jsonPath("$.data[0].translations[1].name").value("Laboratory"));
    }

    @Test
    void getSendsTheVersionAsAStrongEtag() throws Exception {
        when(categories.getCategory(ID)).thenReturn(new VersionedCategory(body(4), 4));

        mvc.perform(get(CATEGORIES + "/" + ID))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"4\""));
    }

    @Test
    void anUnknownCategoryIsA404() throws Exception {
        when(categories.getCategory("nope")).thenThrow(CmsException.categoryNotFound());

        mvc.perform(get(CATEGORIES + "/nope"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    void createAnswers201WithLocationAndEtag() throws Exception {
        when(categories.createCategory(any())).thenReturn(new VersionedCategory(body(0), 0));

        mvc.perform(post(CATEGORIES).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\":\"laboratory-genetic-testing\",\"sortOrder\":5,\"translations\":" + NAMES + "}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", CATEGORIES + "/" + ID))
                .andExpect(header().string("ETag", "\"0\""));
    }

    @Test
    void createChecksTheOrderBeforeTheService() throws Exception {
        mvc.perform(post(CATEGORIES).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slug\":\"laboratory-genetic-testing\",\"sortOrder\":10000,\"translations\":" + NAMES + "}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(categories);
    }

    @Test
    void updatePassesIfMatchAndReturnsTheNewEtag() throws Exception {
        when(categories.updateCategory(eq(ID), eq("\"4\""), any())).thenReturn(new VersionedCategory(body(5), 5));

        mvc.perform(put(CATEGORIES + "/" + ID).header("If-Match", "\"4\"").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sortOrder\":2,\"translations\":[{\"languageCode\":\"zh\",\"name\":\"检验\"}]}"))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"5\""));
    }

    @Test
    void aStaleEditIs412() throws Exception {
        when(categories.updateCategory(eq(ID), any(), any())).thenThrow(CmsException.categoryVersionMismatch());

        mvc.perform(put(CATEGORIES + "/" + ID).header("If-Match", "\"3\"").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sortOrder\":2}"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.type").value("VERSION_MISMATCH"));
    }

    @Test
    void deleteAnswers204() throws Exception {
        mvc.perform(delete(CATEGORIES + "/" + ID).header("If-Match", "\"4\""))
                .andExpect(status().isNoContent());
        verify(categories).deleteCategory(ID, "\"4\"");
    }

    @Test
    void deletingACategoryWithServicesIsAConflictWithTheCount() throws Exception {
        doThrow(CmsException.categoryNotEmpty(3)).when(categories).deleteCategory(ID, "\"4\"");

        mvc.perform(delete(CATEGORIES + "/" + ID).header("If-Match", "\"4\""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("CATEGORY_NOT_EMPTY"))
                .andExpect(jsonPath("$.errors[0].serviceCount").value(3));
    }

    private static AdminCategory body(long version) {
        return new AdminCategory(UUID.fromString(ID), "laboratory-genetic-testing", 5, version, 3, 2,
                Instant.parse("2026-11-30T03:00:00Z"),
                List.of(new CategoryName("km", "មន្ទីរពិសោធន៍"), new CategoryName("en", "Laboratory"),
                        new CategoryName("zh", "检验")));
    }
}
