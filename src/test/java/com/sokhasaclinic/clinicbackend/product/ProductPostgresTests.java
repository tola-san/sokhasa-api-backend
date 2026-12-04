package com.sokhasaclinic.clinicbackend.product;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.cms.service.storage.MediaStorage;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import com.sokhasaclinic.clinicbackend.product.dto.ProductCategoryDtos.CategoryName;
import com.sokhasaclinic.clinicbackend.product.dto.ProductCategoryDtos.CategoryWrite;
import com.sokhasaclinic.clinicbackend.product.dto.ProductCategoryDtos.VersionedCategory;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.AdminProductText;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.AdminProductWrite;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.ProductImageAltText;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.ProductStockItem;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.ProductStockWrite;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.PublicProduct;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.PublicProductDetail;
import com.sokhasaclinic.clinicbackend.product.dto.ProductDtos.VersionedProduct;
import com.sokhasaclinic.clinicbackend.product.service.ProductAdminService;
import com.sokhasaclinic.clinicbackend.product.service.ProductCatalogService;
import com.sokhasaclinic.clinicbackend.product.service.ProductCategoryAdminService;
import com.sokhasaclinic.clinicbackend.product.service.ProductStockService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * Acceptance cases of the product catalogue (PR-01 to PR-21) against a real PostgreSQL database.
 * Set CLINIC_TEST_DATABASE_URL (and _USERNAME / _PASSWORD) to a disposable database to enable it.
 * Each test rolls back.
 */
@SpringBootTest(properties = "scheduling.enabled=false")
@EnabledIfEnvironmentVariable(named = "CLINIC_TEST_DATABASE_URL", matches = "jdbc:postgresql:.+")
@Transactional
class ProductPostgresTests {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("CLINIC_TEST_DATABASE_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("CLINIC_TEST_DATABASE_USERNAME"));
        registry.add("spring.datasource.password", () -> System.getenv("CLINIC_TEST_DATABASE_PASSWORD"));
    }

    private static final List<ProductImageAltText> ALT_TEXTS = List.of(
            new ProductImageAltText("km", "ប្រអប់ថ្នាំ Kinal"),
            new ProductImageAltText("en", "Kinal 500 mg box"),
            new ProductImageAltText("zh", "Kinal 500 毫克药盒"));

    @MockitoBean
    MediaStorage mediaStorage;

    @Autowired
    ProductAdminService admin;

    @Autowired
    ProductCatalogService catalog;

    @Autowired
    ProductCategoryAdminService categories;

    @Autowired
    ProductStockService stock;

    private UUID painFever;

    @BeforeEach
    void setUp() {
        when(mediaStorage.signedUrl(anyString())).thenAnswer(call -> "https://r2.test/" + call.getArgument(0));
        painFever = categories.createCategory(category("pain-fever", "Pain & fever")).data().id();
    }

    @Test
    void newProductStartsAsAnIncompleteDraftAndIsNotPublic() {
        VersionedProduct created = admin.createProduct(write("kinal-500mg", 10, List.of(text("en", "Kinal® 500 mg"))), "Admin");

        assertEquals(0, created.version());
        assertEquals("DRAFT", created.data().status());
        assertEquals("IN_STOCK", created.data().availability());
        assertEquals(List.of("image"), created.data().missingFields());
        assertEquals(List.of("km", "zh"), created.data().missingLanguages());
        assertTrue(catalog.listProducts(Language.EN).isEmpty());
    }

    @Test
    void aDraftMaySaveWithAlmostNothing() {
        AdminProductWrite bare = new AdminProductWrite("bare", painFever, null, null, null, null, null, null,
                null, null, null, null, null);

        VersionedProduct created = admin.createProduct(bare, "Admin");

        assertEquals(List.of("commercialName", "activeIngredients", "priceUsd", "image"), created.data().missingFields());
        assertEquals(List.of("km", "en", "zh"), created.data().missingLanguages());
    }

    @Test
    void activatingWithoutAnImageIsIncomplete() {
        VersionedProduct created = admin.createProduct(write("kinal-500mg", 10, allTexts()), "Admin");

        CmsException incomplete = assertThrows(CmsException.class,
                () -> admin.activate(id(created), etag(created.version())));

        assertEquals("PRODUCT_INCOMPLETE", incomplete.getType());
        assertEquals(List.of(Map.of("field", "image")), incomplete.getErrors());
    }

    @Test
    void aCompleteProductIsPublicInEachLanguage() throws Exception {
        VersionedProduct active = activeProduct("kinal-500mg", 10);

        assertEquals("ACTIVE", active.data().status());
        List<PublicProduct> km = catalog.listProducts(Language.KM);
        assertEquals(1, km.size());
        assertEquals("Kinal® 500 mg km", km.get(0).name());
        assertEquals("pain-fever", km.get(0).categorySlug());
        assertEquals(new BigDecimal("4.50"), km.get(0).priceUsd());
        assertTrue(km.get(0).imageUrl().startsWith("https://r2.test/media/"));
        assertEquals("ប្រអប់ថ្នាំ Kinal", km.get(0).imageAltText());

        PublicProductDetail detail = catalog.detail("kinal-500mg", Language.EN);
        assertEquals("Pain & fever", detail.category().name());
        assertEquals("Do not take more than 4 g a day. en", detail.warnings());
        assertEquals(List.of("Headache", "Fever"), detail.uses());
        assertEquals("KH", detail.countryCode());

        assertEquals(1, catalog.listCategories(Language.EN).size());
        assertEquals(1, catalog.listCategories(Language.EN).get(0).productCount());
    }

    @Test
    void anActiveProductKeepsItsImage() throws Exception {
        VersionedProduct active = activeProduct("kinal-500mg", 10);

        CmsException incomplete = assertThrows(CmsException.class,
                () -> admin.removeImage(id(active), etag(active.version())));

        assertEquals("PRODUCT_INCOMPLETE", incomplete.getType());
    }

    @Test
    void anActiveProductCannotLoseARequiredText() throws Exception {
        VersionedProduct active = activeProduct("kinal-500mg", 10);
        AdminProductText noWarnings = new AdminProductText("zh", "Kinal zh", null, "Summary zh", "Description zh",
                "Box zh", List.of(), null, List.of(), null, null, null);

        CmsException incomplete = assertThrows(CmsException.class, () -> admin.updateProduct(id(active),
                etag(active.version()), update(List.of(noWarnings)), "Admin"));

        assertEquals("PRODUCT_INCOMPLETE", incomplete.getType());
        assertTrue(incomplete.getErrors().contains(Map.of("field", "translations.warnings", "languageCode", "zh")));
    }

    @Test
    void archivingHidesTheProductAndActivatingTwiceIsInvalid() throws Exception {
        VersionedProduct active = activeProduct("kinal-500mg", 10);

        CmsException twice = assertThrows(CmsException.class,
                () -> admin.activate(id(active), etag(active.version())));
        assertEquals("INVALID_TRANSITION", twice.getType());

        VersionedProduct archived = admin.archive(id(active), etag(active.version()));
        assertEquals("ARCHIVED", archived.data().status());
        assertTrue(catalog.listProducts(Language.EN).isEmpty());
        CmsException gone = assertThrows(CmsException.class, () -> catalog.detail("kinal-500mg", Language.EN));
        assertEquals("PRODUCT_NOT_FOUND", gone.getType());

        VersionedProduct again = admin.activate(id(archived), etag(archived.version()));
        assertEquals("ACTIVE", again.data().status());
    }

    @Test
    void slugsAreUniqueAndValid() {
        admin.createProduct(write("kinal-500mg", 10, List.of()), "Admin");

        CmsException taken = assertThrows(CmsException.class,
                () -> admin.createProduct(write("kinal-500mg", 10, List.of()), "Admin"));
        CmsException bad = assertThrows(CmsException.class,
                () -> admin.createProduct(write("Kinal_500", 10, List.of()), "Admin"));

        assertEquals("PRODUCT_SLUG_TAKEN", taken.getType());
        assertEquals("VALIDATION_ERROR", bad.getType());
    }

    @Test
    void altTextIsAddedWithTheImageNotOnCreate() {
        AdminProductText withAlt = new AdminProductText("en", "Kinal", null, null, null, null, List.of(), null,
                List.of(), null, null, "Box");

        CmsException refused = assertThrows(CmsException.class,
                () -> admin.createProduct(write("kinal-500mg", 10, List.of(withAlt)), "Admin"));

        assertEquals("VALIDATION_ERROR", refused.getType());
    }

    @Test
    void aStaleEtagIsRefused() {
        VersionedProduct created = admin.createProduct(write("kinal-500mg", 10, List.of()), "Admin");

        CmsException stale = assertThrows(CmsException.class,
                () -> admin.updateProduct(id(created), etag(created.version() + 3), update(List.of()), "Admin"));

        assertEquals("VERSION_MISMATCH", stale.getType());
    }

    @Test
    void publicOrderFollowsSortOrderThenName() throws Exception {
        activeProduct("zeta", 1);
        activeProduct("alpha", 2);

        List<String> slugs = catalog.listProducts(Language.EN).stream().map(PublicProduct::slug).toList();

        assertEquals(List.of("zeta", "alpha"), slugs);
    }

    @Test
    void receptionSwitchesStockAndAnOpenEditorMustReload() throws Exception {
        VersionedProduct active = activeProduct("kinal-500mg", 10);

        ProductStockItem out = stock.set(id(active), new ProductStockWrite("OUT_OF_STOCK"), "Reception 1");

        assertEquals("OUT_OF_STOCK", out.availability());
        assertEquals("Reception 1", out.availabilityChangedBy());
        assertNotNull(out.availabilityChangedAt());
        assertEquals("OUT_OF_STOCK", catalog.listProducts(Language.EN).get(0).availability());
        assertEquals("OUT_OF_STOCK", stock.list(null).get(0).availability());
        assertEquals(1, stock.list("kinal").size());
        assertTrue(stock.list("nothing").isEmpty());

        CmsException stale = assertThrows(CmsException.class,
                () -> admin.updateProduct(id(active), etag(active.version()), update(List.of()), "Admin"));
        assertEquals("VERSION_MISMATCH", stale.getType());
    }

    @Test
    void settingTheSameStockAgainChangesNothing() throws Exception {
        VersionedProduct active = activeProduct("kinal-500mg", 10);

        ProductStockItem same = stock.set(id(active), new ProductStockWrite("IN_STOCK"), "Reception 1");

        assertNull(same.availabilityChangedBy());
        assertEquals(active.version(), admin.getProduct(id(active)).version());
    }

    @Test
    void theStockSwitchOnlyReachesActiveProducts() {
        VersionedProduct draft = admin.createProduct(write("kinal-500mg", 10, List.of()), "Admin");

        CmsException notFound = assertThrows(CmsException.class,
                () -> stock.set(id(draft), new ProductStockWrite("OUT_OF_STOCK"), "Reception 1"));
        CmsException invalid = assertThrows(CmsException.class,
                () -> stock.set(id(draft), new ProductStockWrite("SOLD_OUT"), "Reception 1"));

        assertEquals("PRODUCT_NOT_FOUND", notFound.getType());
        assertEquals("VALIDATION_ERROR", invalid.getType());
    }

    @Test
    void aCategoryNeedsEveryNameAndCanBeDeletedOnlyWhenEmpty() {
        CmsException missing = assertThrows(CmsException.class, () -> categories.createCategory(
                new CategoryWrite("skin", 2, List.of(new CategoryName("en", "Skin")))));
        assertEquals("TRANSLATION_MISSING", missing.getType());

        VersionedProduct draft = admin.createProduct(write("kinal-500mg", 10, List.of()), "Admin");
        admin.archive(id(draft), etag(draft.version()));
        VersionedCategory painFeverCategory = categories.getCategory(painFever.toString());
        CmsException notEmpty = assertThrows(CmsException.class, () -> categories.deleteCategory(
                painFever.toString(), etag(painFeverCategory.version())));
        assertEquals("PRODUCT_CATEGORY_NOT_EMPTY", notEmpty.getType());
        assertEquals(1, painFeverCategory.data().productCount());
        assertEquals(0, painFeverCategory.data().activeProductCount());

        VersionedCategory skin = categories.createCategory(category("skin", "Skin"));
        categories.deleteCategory(skin.data().id().toString(), etag(skin.version()));
        assertEquals(1, categories.listCategories().size());
    }

    /** Regression: listing crashed with a NullPointerException when no product had a photo. */
    @Test
    void adminListShowsDraftsWithoutPhotos() {
        admin.createProduct(write("kinal-500mg", 10, List.of()), "Admin");
        admin.createProduct(write("smecta-3g", 20, List.of()), "Admin");

        List<String> slugs = admin.listProducts(null).stream().map(product -> product.slug()).toList();

        assertEquals(List.of("kinal-500mg", "smecta-3g"), slugs);
        assertNull(admin.listProducts("DRAFT").get(0).imageUrl());
    }

    @Test
    void adminListMixesProductsWithAndWithoutPhotos() throws Exception {
        activeProduct("kinal-500mg", 10);
        admin.createProduct(write("smecta-3g", 20, List.of()), "Admin");

        var listed = admin.listProducts(null);

        assertEquals(2, listed.size());
        assertNotNull(listed.get(0).imageUrl());
        assertNull(listed.get(1).imageUrl());
        assertEquals(1, catalog.listProducts(Language.EN).size());
    }

    // ---- Helpers ------------------------------------------------------------------------------

    private VersionedProduct activeProduct(String slug, int sortOrder) throws Exception {
        VersionedProduct created = admin.createProduct(write(slug, sortOrder, allTexts()), "Admin");
        VersionedProduct withImage = admin.replaceImage(id(created), etag(created.version()), png(), ALT_TEXTS);
        return admin.activate(id(withImage), etag(withImage.version()));
    }

    private AdminProductWrite write(String slug, int sortOrder, List<AdminProductText> texts) {
        return new AdminProductWrite(slug, painFever, "Kinal® 500 mg", "Paracetamol 500 mg + Caffeine 50 mg",
                "Laboratoires PPM", "Phnom Penh", "KH", "MoH Cambodia", false, null, new BigDecimal("4.5"),
                sortOrder, texts);
    }

    private AdminProductWrite update(List<AdminProductText> texts) {
        return new AdminProductWrite(null, painFever, "Kinal® 500 mg", "Paracetamol 500 mg + Caffeine 50 mg",
                null, null, "KH", null, null, null, new BigDecimal("4.50"), 10, texts);
    }

    private static List<AdminProductText> allTexts() {
        return List.of(text("km", "Kinal® 500 mg km"), text("en", "Kinal® 500 mg en"), text("zh", "Kinal® 500 mg zh"));
    }

    private static AdminProductText text(String language, String name) {
        return new AdminProductText(language, name, null, "Fast relief. " + language,
                "Paracetamol with caffeine. " + language, "Box of 100 capsules " + language,
                List.of("Headache", "Fever"), null, List.of(), "Do not take more than 4 g a day. " + language, null,
                null);
    }

    private static CategoryWrite category(String slug, String englishName) {
        return new CategoryWrite(slug, 1, List.of(new CategoryName("km", englishName + " km"),
                new CategoryName("en", englishName), new CategoryName("zh", englishName + " zh")));
    }

    private static MockMultipartFile png() throws Exception {
        BufferedImage image = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return new MockMultipartFile("image", "product.png", "image/png", bytes.toByteArray());
    }

    private static String id(VersionedProduct product) {
        return product.data().id().toString();
    }

    private static String etag(long version) {
        return "\"" + version + "\"";
    }
}
