package com.sokhasaclinic.clinicbackend.clinicservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sokhasaclinic.clinicbackend.clinicservice.dto.AdminServiceDtos.AdminServiceCreate;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.AdminServiceDtos.AdminServiceText;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.AdminServiceDtos.AdminServiceUpdate;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.AdminServiceDtos.VersionedService;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.PublicServiceResponse;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.AdminCategory;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.CategoryCreate;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.CategoryName;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.CategoryUpdate;
import com.sokhasaclinic.clinicbackend.clinicservice.dto.ServiceCategoryDtos.VersionedCategory;
import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceStatus;
import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.cms.service.storage.MediaStorage;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service catalogue management (SC, approved November 30, 2026) against a real PostgreSQL database:
 * the acceptance cases for creating services and managing categories. Set CLINIC_TEST_DATABASE_URL
 * (and _USERNAME / _PASSWORD) to a disposable database to enable it. Each test rolls back.
 */
@SpringBootTest(properties = "scheduling.enabled=false")
@EnabledIfEnvironmentVariable(named = "CLINIC_TEST_DATABASE_URL", matches = "jdbc:postgresql:.+")
@Transactional
class ServiceCatalogueManagementPostgresTests {

    /**
     * Not one of the seeded slugs (V6 seeds laboratory-genetic-testing, among others), so a test
     * category never collides with the seed data.
     */
    private static final String TEST_CATEGORY = "sc-test-category";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("CLINIC_TEST_DATABASE_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("CLINIC_TEST_DATABASE_USERNAME"));
        registry.add("spring.datasource.password", () -> System.getenv("CLINIC_TEST_DATABASE_PASSWORD"));
    }

    @MockitoBean
    MediaStorage mediaStorage;

    @Autowired
    ServiceAdminService services;

    @Autowired
    ServiceCategoryAdminService categories;

    @Autowired
    ServiceCatalogService catalog;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void newServiceStartsInactiveWithTheMissingLanguagesListed() {
        VersionedService created = services.createService(create("internal-medicine", seededCategory(),
                List.of(text("en", "Internal Medicine"))));

        assertEquals(0, created.version());
        assertEquals("INACTIVE", created.data().status());
        assertEquals(List.of("km", "zh"), created.data().missingLanguages());
        assertFalse(publicSlugs().contains("internal-medicine"));
    }

    @Test
    void activationNeedsEveryLanguageThenTheServiceIsPublic() {
        VersionedService created = services.createService(create("internal-medicine", seededCategory(),
                List.of(text("en", "Internal Medicine"))));
        String id = created.data().id().toString();

        CmsException missing = assertThrows(CmsException.class,
                () -> services.changeStatus(id, etag(created.version()), ServiceStatus.ACTIVE));
        assertEquals("TRANSLATION_MISSING", missing.getType());

        VersionedService texts = services.updateService(id, etag(created.version()), new AdminServiceUpdate(30, 10,
                null, null, 1, List.of(text("km", "វេជ្ជសាស្ត្រផ្ទៃក្នុង"), text("zh", "内科"))));
        services.changeStatus(id, etag(texts.version()), ServiceStatus.ACTIVE);

        assertTrue(publicSlugs().contains("internal-medicine"));
    }

    @Test
    void slugsAreCheckedAndUnique() {
        String category = seededCategory();
        services.createService(create("internal-medicine", category, List.of()));

        assertEquals("SERVICE_SLUG_TAKEN", assertThrows(CmsException.class,
                () -> services.createService(create("internal-medicine", category, List.of()))).getType());
        assertEquals("VALIDATION_ERROR", assertThrows(CmsException.class,
                () -> services.createService(create("Internal_Medicine", category, List.of()))).getType());
    }

    @Test
    void anUnknownCategoryIsAValidationError() {
        CmsException error = assertThrows(CmsException.class, () -> services.createService(
                create("internal-medicine", "5b0e8f0e-7c1d-4b1e-9a43-1d2f0f6d1a01", List.of())));
        assertEquals("VALIDATION_ERROR", error.getType());
        assertEquals("categoryId", error.getErrors().getFirst().get("field"));
    }

    @Test
    void movingAServiceChangesOnlyItsCategory() {
        VersionedCategory target = categories.createCategory(category(TEST_CATEGORY, 9));
        var service = services.listServices().getFirst();

        VersionedService moved = services.updateService(service.id().toString(), etag(service.version()),
                new AdminServiceUpdate(service.durationMinutes(), service.bufferMinutes(), service.priceUsd(),
                        service.originalPriceUsd(), service.sortOrder(), List.of(),
                        target.data().id().toString(), null));

        assertEquals(TEST_CATEGORY, moved.data().categorySlug());
        assertEquals("SC Test Category", moved.data().categoryName());
    }

    @Test
    void theSlugOfAServiceCannotBeChanged() {
        var service = services.listServices().getFirst();
        CmsException error = assertThrows(CmsException.class, () -> services.updateService(service.id().toString(),
                etag(service.version()), new AdminServiceUpdate(30, 10, null, null, 1, List.of(), null, "new-slug")));
        assertEquals("VALIDATION_ERROR", error.getType());
    }

    @Test
    void aCategoryNeedsEveryLanguage() {
        CmsException error = assertThrows(CmsException.class, () -> categories.createCategory(
                new CategoryCreate(TEST_CATEGORY, 5, List.of(new CategoryName("en", "Laboratory")))));
        assertEquals("TRANSLATION_MISSING", error.getType());
        assertEquals(0, jdbc.queryForObject(
                "select count(*) from clinic.service_category where slug = ?", Integer.class, TEST_CATEGORY));
    }

    @Test
    void renamingOneLanguageKeepsTheOthersAndBumpsTheVersion() {
        VersionedCategory created = categories.createCategory(category(TEST_CATEGORY, 5));
        String id = created.data().id().toString();

        VersionedCategory renamed = categories.updateCategory(id, etag(created.version()),
                new CategoryUpdate(5, List.of(new CategoryName("zh", "检验")), null));

        assertEquals(created.version() + 1, renamed.version());
        assertEquals(List.of("ប្រភេទសាកល្បង", "SC Test Category", "检验"),
                renamed.data().translations().stream().map(CategoryName::name).toList());
        assertEquals("VERSION_MISMATCH", assertThrows(CmsException.class, () -> categories.updateCategory(id,
                etag(created.version()), new CategoryUpdate(6, List.of(), null))).getType());
    }

    @Test
    void onlyAnEmptyCategoryCanBeDeleted() {
        AdminCategory seeded = categories.listCategories().getFirst();
        assertTrue(seeded.serviceCount() > 0);
        CmsException notEmpty = assertThrows(CmsException.class,
                () -> categories.deleteCategory(seeded.id().toString(), etag(seeded.version())));
        assertEquals("CATEGORY_NOT_EMPTY", notEmpty.getType());

        VersionedCategory empty = categories.createCategory(category(TEST_CATEGORY, 5));
        categories.deleteCategory(empty.data().id().toString(), etag(empty.version()));
        assertFalse(categories.listCategories().stream().anyMatch(item -> item.id().equals(empty.data().id())));
    }

    @Test
    void aCategoryWithOnlyInactiveServicesShowsZeroActive() {
        VersionedCategory created = categories.createCategory(category(TEST_CATEGORY, 5));
        services.createService(create("genetic-testing", created.data().id().toString(), List.of()));

        AdminCategory listed = categories.listCategories().stream()
                .filter(item -> item.id().equals(created.data().id()))
                .findFirst()
                .orElseThrow();
        assertEquals(1, listed.serviceCount());
        assertEquals(0, listed.activeServiceCount());
    }

    private String seededCategory() {
        return categories.listCategories().getFirst().id().toString();
    }

    private List<String> publicSlugs() {
        return catalog.listPublicServices(Language.EN).stream().map(PublicServiceResponse::slug).toList();
    }

    private static AdminServiceCreate create(String slug, String categoryId, List<AdminServiceText> texts) {
        return new AdminServiceCreate(slug, categoryId, 30, 10, null, null, 1, texts);
    }

    private static AdminServiceText text(String languageCode, String name) {
        return new AdminServiceText(languageCode, name, name + ".", null);
    }

    private static CategoryCreate category(String slug, int sortOrder) {
        return new CategoryCreate(slug, sortOrder, List.of(
                new CategoryName("km", "ប្រភេទសាកល្បង"),
                new CategoryName("en", "SC Test Category"),
                new CategoryName("zh", "测试类别")));
    }

    private static String etag(long version) {
        return "\"" + version + "\"";
    }
}
