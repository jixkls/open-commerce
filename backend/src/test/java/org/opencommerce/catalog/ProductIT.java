package org.opencommerce.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.catalog.dto.AdminProductImageResponse;
import org.opencommerce.catalog.dto.UpdateProductVariantRequest;
import org.opencommerce.catalog.service.ProductService;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.AdminUserFixtures;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.storage.ObjectStorage;
import org.opencommerce.storage.dto.ImageVariant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProductIT {

    private static final String URL = "/api/admin/products";
    private static final String CATEGORIES_URL = "/api/admin/categories";
    private static final String EMAIL = "products@example.com";
    private static final RequestPostProcessor CATALOG = user(EMAIL).authorities(
            new SimpleGrantedAuthority(AdminRole.OPERATOR.authority()),
            new SimpleGrantedAuthority(AdminModule.CATALOG.authority()));

    @TempDir
    static Path tempMediaDir;

    @DynamicPropertySource
    static void storageProps(DynamicPropertyRegistry registry) {
        registry.add("opencommerce.storage.local.root-dir", () -> tempMediaDir.toString());
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    AdminUserRepository users;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ProductService productService;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    ObjectStorage objectStorage;

    private Cookie csrf;

    @BeforeEach
    void setUp() {
        AdminUserFixtures.ensure(users, new AdminUser("Products", EMAIL, "hash", AdminRole.OPERATOR, Set.of(AdminModule.CATALOG)));
        csrf = mvc.get().uri("/api/admin/auth/session").exchange().getResponse().getCookie("XSRF-TOKEN");
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM product_image").update();
        jdbc.sql("DELETE FROM product_variant").update();
        jdbc.sql("DELETE FROM product_category").update();
        jdbc.sql("DELETE FROM product").update();
        jdbc.sql("DELETE FROM category").update();
    }

    @Test
    void fullProductLifecycleWithSanitizationVariantsImagesReorderPublishArchiveAndHistory() throws Exception {
        UUID mainCat = createCategory("shirts", true);
        UUID extraCat = createCategory("featured", true);

        MvcTestResult created = post(URL, """
                {
                  "mainCategoryId": "%s",
                  "extraCategoryIds": ["%s"],
                  "name": "Camiseta Básica",
                  "slug": "camiseta-basica",
                  "descriptionHtml": "<p>Algodão 100%%</p><script>alert(1)</script><img src=x onerror=alert(2)>",
                  "seoTitle": "Camiseta Básica Algodão",
                  "seoDescription": "Conforto diário",
                  "ncm": "61091000",
                  "originCode": "0",
                  "defaultCfop": "5102",
                  "cstCsosn": "102",
                  "cClassTrib": "000001"
                }
                """.formatted(mainCat, extraCat));
        assertThat(created).hasStatus(201).bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.status").isEqualTo("DRAFT");
            assertThat(json).extractingPath("$.descriptionHtml").isEqualTo("<p>Algodão 100%</p>");
            assertThat(json).extractingPath("$.extraCategoryIds[0]").isEqualTo(extraCat.toString());
            assertThat(json).extractingPath("$.missingActivationRequirements")
                    .asList().containsExactly("MISSING_ACTIVE_VARIANT", "MISSING_IMAGE");
        });
        UUID productId = UUID.fromString(JsonPath.read(created.getResponse().getContentAsString(), "$.id"));

        // Activation blocked with all missing requirements before variant and image.
        assertThat(patch(URL + "/" + productId + "/status", """
                {"status":"ACTIVE","version":0}
                """)).hasStatus(422).bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.type")
                    .isEqualTo("https://open-commerce.dev/problems/product-activation-requirements");
            assertThat(json).extractingPath("$.missingRequirements")
                    .asList().containsExactly("MISSING_ACTIVE_VARIANT", "MISSING_IMAGE");
        });

        // Add variant with options, price, weight, and dimensions.
        MvcTestResult createdVariant = post(URL + "/" + productId + "/variants", """
                {
                  "sku": "CAM-PRT-M",
                  "gtin": "7891234567895",
                  "optionValues": {"Tamanho": "M", "Cor": "Preta"},
                  "price": 79.90,
                  "compareAtPrice": 99.90,
                  "weightGrams": 250,
                  "heightCm": 5,
                  "widthCm": 20,
                  "lengthCm": 30,
                  "active": true
                }
                """);
        assertThat(createdVariant).hasStatus(201);
        UUID variantId = UUID.fromString(JsonPath.read(createdVariant.getResponse().getContentAsString(), "$.id"));

        // Upload two real PNG images and reorder them.
        UUID img1 = uploadValidImage(productId, "first.png", "Frente");
        UUID img2 = uploadValidImage(productId, "second.png", "Costas");

        MvcTestResult reordered = put(URL + "/" + productId + "/images/order", """
                {"imageIds": ["%s", "%s"]}
                """.formatted(img2, img1));
        assertThat(reordered).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$[0].id").isEqualTo(img2.toString());
            assertThat(json).extractingPath("$[0].displayOrder").isEqualTo(0);
            assertThat(json).extractingPath("$[1].id").isEqualTo(img1.toString());
            assertThat(json).extractingPath("$[1].displayOrder").isEqualTo(1);
        });

        // Publish now succeeds.
        assertThat(patch(URL + "/" + productId + "/status", """
                {"status":"ACTIVE","version":0}
                """)).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.status").isEqualTo("ACTIVE");
            assertThat(json).extractingPath("$.version").isEqualTo(1);
        });

        // Active product rejects deactivating the last active variant and removing the last image.
        assertThat(put(URL + "/" + productId + "/variants/" + variantId, """
                {
                  "sku": "CAM-PRT-M",
                  "price": 79.90,
                  "weightGrams": 250,
                  "heightCm": 5,
                  "widthCm": 20,
                  "lengthCm": 30,
                  "active": false,
                  "version": 0
                }
                """)).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/product-activation-requirements");

        assertThat(mvc.delete().uri(URL + "/{productId}/images/{imageId}", productId, img2)
                .with(CATALOG).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue()))
                .hasStatus(204);
        assertThat(mvc.delete().uri(URL + "/{productId}/images/{imageId}", productId, img1)
                .with(CATALOG).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue()))
                .hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/product-activation-requirements");

        // Update variant price and check Envers history records it with EMAIL.
        assertThat(put(URL + "/" + productId + "/variants/" + variantId, """
                {
                  "sku": "CAM-PRT-M",
                  "price": 89.90,
                  "weightGrams": 250,
                  "heightCm": 5,
                  "widthCm": 20,
                  "lengthCm": 30,
                  "active": true,
                  "version": 0
                }
                """)).hasStatusOk().bodyJson().extractingPath("$.version").isEqualTo(1);

        assertThat(mvc.get().uri(URL + "/{productId}/variants/{variantId}/history", productId, variantId).with(CATALOG))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    assertThat(json).extractingPath("$.length()").isEqualTo(2);
                    assertThat(json).extractingPath("$[0].changedBy").isEqualTo(EMAIL);
                    assertThat(json).extractingPath("$[0].kind").isEqualTo("UPDATED");
                });

        // Updating a variant on an ACTIVE product with a duplicate SKU must return 422, not 500 from auto-flush.
        MvcTestResult secondVariant = post(URL + "/" + productId + "/variants", """
                {
                  "sku": "CAM-PRT-G",
                  "price": 89.90,
                  "weightGrams": 260,
                  "heightCm": 5,
                  "widthCm": 20,
                  "lengthCm": 30,
                  "active": true
                }
                """);
        assertThat(secondVariant).hasStatus(201);
        UUID secondVariantId = UUID.fromString(readJson(secondVariant, "$.id"));

        assertThat(put(URL + "/" + productId + "/variants/" + secondVariantId, """
                {
                  "sku": "CAM-PRT-M",
                  "price": 89.90,
                  "weightGrams": 260,
                  "heightCm": 5,
                  "widthCm": 20,
                  "lengthCm": 30,
                  "active": true,
                  "version": 0
                }
                """)).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/variant-sku-duplicate");

        // Archive removes product from ACTIVE filter while preserving it in admin list and detail.
        assertThat(patch(URL + "/" + productId + "/status", """
                {"status":"ARCHIVED","version":1}
                """)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("ARCHIVED");

        assertThat(mvc.get().uri(URL + "?status=ACTIVE").with(CATALOG)).hasStatusOk().bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(mvc.get().uri(URL + "?status=ARCHIVED&search=CAM-PRT-M").with(CATALOG)).hasStatusOk().bodyJson()
                .extractingPath("$.items[0].id").isEqualTo(productId.toString());
        assertThat(mvc.get().uri(URL + "?categoryId=" + extraCat).with(CATALOG)).hasStatusOk().bodyJson()
                .extractingPath("$.items[0].id").isEqualTo(productId.toString());

        // Product Envers history tracks creation + status changes.
        assertThat(mvc.get().uri(URL + "/{id}/history", productId).with(CATALOG)).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.length()").isEqualTo(3);
                    assertThat(json).extractingPath("$[0].changedBy").isEqualTo(EMAIL);
                    assertThat(json).extractingPath("$[0].kind").isEqualTo("UPDATED");
                });

        // Audit log contains writes.
        assertThat(jdbc.sql("SELECT action FROM audit_log WHERE entity_id = :id")
                .param("id", productId).query(String.class).list())
                .contains("CREATE_PRODUCT", "UPDATE_PRODUCT_STATUS", "REORDER_PRODUCT_IMAGES");
    }

    @Test
    void enforcesValidationUniqueConstraintsFiscalFormatsAndFakeImageRejection() {
        UUID categoryId = createCategory("shoes", true);

        // Missing main category -> 400.
        assertThat(post(URL, """
                {"name":"No Cat","slug":"no-cat"}
                """)).hasStatus(400);

        // Invalid fiscal formats -> 400.
        assertThat(post(URL, """
                {"mainCategoryId":"%s","name":"Bad NCM","slug":"bad-ncm","ncm":"123"}
                """.formatted(categoryId))).hasStatus(400);
        assertThat(post(URL, """
                {"mainCategoryId":"%s","name":"Bad Origin","slug":"bad-origin","originCode":"9"}
                """.formatted(categoryId))).hasStatus(400);
        assertThat(post(URL, """
                {"mainCategoryId":"%s","name":"Bad CFOP","slug":"bad-cfop","defaultCfop":"9999"}
                """.formatted(categoryId))).hasStatus(400);
        assertThat(post(URL, """
                {"mainCategoryId":"%s","name":"Bad CST","slug":"bad-cst","cstCsosn":"1"}
                """.formatted(categoryId))).hasStatus(400);
        assertThat(post(URL, """
                {"mainCategoryId":"%s","name":"Bad Class","slug":"bad-class","cClassTrib":"12"}
                """.formatted(categoryId))).hasStatus(400);

        // Null item in extraCategoryIds -> 400 validation-error (not 500 NPE during deserialization).
        assertThat(post(URL, """
                {"mainCategoryId":"%s","extraCategoryIds":[null],"name":"Null Extra","slug":"null-extra"}
                """.formatted(categoryId))).hasStatus(400).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/validation-error");

        // Duplicate slug -> 422.
        MvcTestResult first = post(URL, """
                {"mainCategoryId":"%s","name":"Shoe One","slug":"shoe-one"}
                """.formatted(categoryId));
        assertThat(first).hasStatus(201);
        UUID productId = UUID.fromString(
                readJson(first, "$.id"));

        // Out-of-range page still reports the real totalPages instead of 0.
        assertThat(mvc.get().uri(URL + "?page=5&size=20").with(CATALOG)).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.items").asList().isEmpty();
            assertThat(json).extractingPath("$.totalItems").isEqualTo(1);
            assertThat(json).extractingPath("$.totalPages").isEqualTo(1);
        });

        assertThat(post(URL, """
                {"mainCategoryId":"%s","name":"Shoe Dup","slug":"shoe-one"}
                """.formatted(categoryId))).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/product-slug-duplicate");

        // Negative price -> 400.
        assertThat(post(URL + "/" + productId + "/variants", """
                {"sku":"SHOE-NEG","price":-1.00,"active":true}
                """)).hasStatus(400);

        // Duplicate SKU -> 422.
        assertThat(post(URL + "/" + productId + "/variants", """
                {"sku":"SHOE-1","price":100.00,"active":true}
                """)).hasStatus(201);
        assertThat(post(URL + "/" + productId + "/variants", """
                {"sku":"SHOE-1","price":120.00,"active":true}
                """)).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/variant-sku-duplicate");

        // Stale version conflict -> 422.
        assertThat(put(URL + "/" + productId, """
                {"mainCategoryId":"%s","name":"Updated","slug":"shoe-one","version":5}
                """.formatted(categoryId))).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/product-conflict");

        // Fake image with .jpg extension rejected -> 422.
        MockMultipartFile fakeImage = new MockMultipartFile(
                "file", "evil.jpg", "image/jpeg", "<html>not an image</html>".getBytes(StandardCharsets.UTF_8));
        assertThat(mvc.post().uri(URL + "/{productId}/images", productId)
                .with(CATALOG).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .multipart().file(fakeImage))
                .hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/invalid-image");

        // DB-level FK RESTRICT prevents deleting a product referenced by a variant, and CHECK rejects negative price.
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM product WHERE id = :id").param("id", productId).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("UPDATE product_variant SET price = -5.00 WHERE sku = 'SHOE-1'").update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void forbidsModifyingOrTruncatingProductAuditTables() {
        UUID categoryId = createCategory("aud-cat", true);
        MvcTestResult created = post(URL, """
                {"mainCategoryId":"%s","name":"Audited","slug":"audited"}
                """.formatted(categoryId));
        UUID productId = UUID.fromString(readJson(created, "$.id"));
        assertThat(jdbc.sql("SELECT count(*) FROM product_aud WHERE id = :id").param("id", productId)
                .query(Long.class).single()).isEqualTo(1L);

        assertAppendOnly("product_aud", "UPDATE product_aud SET name = 'tampered' WHERE id = :id", productId);
        assertAppendOnly("product_aud", "DELETE FROM product_aud WHERE id = :id", productId);
        assertAppendOnly("product_aud", "TRUNCATE product_aud", null);
        assertAppendOnly("product_category_aud", "TRUNCATE product_category_aud", null);
        assertAppendOnly("product_variant_aud", "TRUNCATE product_variant_aud", null);
    }

    @Test
    void requiresLoginCatalogModuleAndCsrfAcrossRoles() {
        UUID categoryId = createCategory("sec-cat", true);
        MvcTestResult created = post(URL, """
                {"mainCategoryId":"%s","name":"Protected","slug":"protected"}
                """.formatted(categoryId));
        UUID productId = UUID.fromString(readJson(created, "$.id"));

        assertThat(mvc.get().uri(URL)).hasStatus(401);
        for (AdminRole role : AdminRole.values()) {
            RequestPostProcessor catalogRole = user(EMAIL).authorities(
                    new SimpleGrantedAuthority(role.authority()),
                    new SimpleGrantedAuthority(AdminModule.CATALOG.authority()));
            assertThat(mvc.get().uri(URL).with(catalogRole)).hasStatusOk();
            assertThat(mvc.get().uri(URL + "/{id}", productId).with(catalogRole)).hasStatusOk();
        }

        for (AdminRole role : List.of(AdminRole.OPERATOR, AdminRole.MANAGER)) {
            RequestPostProcessor ordersOnly = user(EMAIL).authorities(
                    new SimpleGrantedAuthority(role.authority()),
                    new SimpleGrantedAuthority(AdminModule.ORDERS.authority()));
            assertThat(mvc.get().uri(URL).with(ordersOnly)).hasStatus(403);
            assertThat(mvc.get().uri(URL + "/{id}", productId).with(ordersOnly)).hasStatus(403);
            assertThat(mvc.get().uri(URL + "/{id}/history", productId).with(ordersOnly)).hasStatus(403);
            assertThat(mvc.post().uri(URL).with(ordersOnly).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"mainCategoryId\":\"%s\",\"name\":\"X\",\"slug\":\"x\"}".formatted(categoryId)))
                    .hasStatus(403);
        }

        assertThat(mvc.post().uri(URL).with(CATALOG)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mainCategoryId\":\"%s\",\"name\":\"X\",\"slug\":\"x\"}".formatted(categoryId)))
                .hasStatus(403);
    }

    @Test
    void updateVariantNoOpWithJsonbOptionsDoesNotBumpVersionOrCreateGhostRevision() {
        UUID categoryId = createCategory("noop-cat", true);
        MvcTestResult created = post(URL, """
                {"mainCategoryId":"%s","name":"NoOp Product","slug":"noop-product"}
                """.formatted(categoryId));
        assertThat(created).hasStatus(201);
        UUID productId = UUID.fromString(readJson(created, "$.id"));

        MvcTestResult createdVariant = post(URL + "/" + productId + "/variants", """
                {
                  "sku": "NOOP-1",
                  "optionValues": {"Tamanho": "M", "Cor": "Preta"},
                  "price": 79.90,
                  "weightGrams": 250,
                  "heightCm": 5,
                  "widthCm": 20,
                  "lengthCm": 30,
                  "active": true
                }
                """);
        assertThat(createdVariant).hasStatus(201);
        UUID variantId = UUID.fromString(readJson(createdVariant, "$.id"));

        assertThat(put(URL + "/" + productId + "/variants/" + variantId, """
                {
                  "sku": "NOOP-1",
                  "optionValues": {"Cor": "Preta", "Tamanho": "M"},
                  "price": 79.90,
                  "weightGrams": 250,
                  "heightCm": 5,
                  "widthCm": 20,
                  "lengthCm": 30,
                  "active": true,
                  "version": 0
                }
                """)).hasStatusOk().bodyJson().extractingPath("$.version").isEqualTo(0);

        assertThat(mvc.get().uri(URL + "/{id}", productId).with(CATALOG))
                .hasStatusOk().bodyJson().extractingPath("$.variants[0].version").isEqualTo(0);
        assertThat(mvc.get().uri(URL + "/{productId}/variants/{variantId}/history", productId, variantId).with(CATALOG))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    assertThat(json).extractingPath("$.length()").isEqualTo(1);
                    assertThat(json).extractingPath("$[0].kind").isEqualTo("CREATED");
                });
    }

    @Test
    void concurrentVariantDeactivationsCannotLeaveActiveProductWithoutActiveVariant() throws Exception {
        UUID categoryId = createCategory("conc-cat", true);
        MvcTestResult created = post(URL, """
                {"mainCategoryId":"%s","name":"Concurrent Product","slug":"concurrent-product"}
                """.formatted(categoryId));
        assertThat(created).hasStatus(201);
        UUID productId = UUID.fromString(readJson(created, "$.id"));

        UUID v1 = UUID.fromString(readJson(post(URL + "/" + productId + "/variants", """
                {"sku":"CONC-1","price":50.00,"weightGrams":200,"heightCm":5,"widthCm":10,"lengthCm":15,"active":true}
                """), "$.id"));
        UUID v2 = UUID.fromString(readJson(post(URL + "/" + productId + "/variants", """
                {"sku":"CONC-2","price":50.00,"weightGrams":200,"heightCm":5,"widthCm":10,"lengthCm":15,"active":true}
                """), "$.id"));
        uploadValidImage(productId, "cover.png", "Cover");

        assertThat(patch(URL + "/" + productId + "/status", """
                {"status":"ACTIVE","version":0}
                """)).hasStatusOk();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        List<Throwable> failures = new CopyOnWriteArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> f1 = executor.submit(() -> deactivateVariantConcurrently(productId, v1, "CONC-1", ready, start, succeeded, failures));
            Future<?> f2 = executor.submit(() -> deactivateVariantConcurrently(productId, v2, "CONC-2", ready, start, succeeded, failures));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        }

        assertThat(succeeded.get()).isEqualTo(1);
        assertThat(failures).hasSize(1);
        assertThat(failures.getFirst())
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("product-activation-requirements");

        long activeCount = jdbc.sql("SELECT count(*) FROM product_variant WHERE product_id = :id AND active = true")
                .param("id", productId).query(Long.class).single();
        assertThat(activeCount).isEqualTo(1L);
    }

    @Test
    void imageStorageCleansUpOnUploadRollbackAndDeletesOnlyAfterCommit() throws Exception {
        UUID categoryId = createCategory("storage-cat", true);
        MvcTestResult created = post(URL, """
                {"mainCategoryId":"%s","name":"Storage Product","slug":"storage-product"}
                """.formatted(categoryId));
        assertThat(created).hasStatus(201);
        UUID productId = UUID.fromString(readJson(created, "$.id"));
        byte[] pngBytes = validPngBytes();

        // Upload inside a transaction that rolls back: files exist before rollback and are cleaned up after rollback.
        String[] rolledBackKey = new String[1];
        runAsCatalogAdmin(() -> transactionTemplate.executeWithoutResult(status -> {
            AdminProductImageResponse uploaded = productService.uploadImage(productId, pngBytes, "rollback.png", "Alt");
            rolledBackKey[0] = uploaded.storageKey();
            for (ImageVariant variant : ImageVariant.values()) {
                assertThat(objectStorage.existsPublic(variant.keyFor(rolledBackKey[0]))).isTrue();
            }
            status.setRollbackOnly();
        }));
        assertThat(jdbc.sql("SELECT count(*) FROM product_image WHERE product_id = :id")
                .param("id", productId).query(Long.class).single()).isZero();
        for (ImageVariant variant : ImageVariant.values()) {
            assertThat(objectStorage.existsPublic(variant.keyFor(rolledBackKey[0]))).isFalse();
        }

        // Upload and commit normally.
        AdminProductImageResponse[] committed = new AdminProductImageResponse[1];
        runAsCatalogAdmin(() -> committed[0] = productService.uploadImage(productId, pngBytes, "keep.png", "Keep"));
        UUID imageId = committed[0].id();
        String committedKey = committed[0].storageKey();
        for (ImageVariant variant : ImageVariant.values()) {
            assertThat(objectStorage.existsPublic(variant.keyFor(committedKey))).isTrue();
        }

        // Delete inside a rolled-back transaction: files remain both during and after the transaction.
        runAsCatalogAdmin(() -> transactionTemplate.executeWithoutResult(status -> {
            productService.deleteImage(productId, imageId);
            for (ImageVariant variant : ImageVariant.values()) {
                assertThat(objectStorage.existsPublic(variant.keyFor(committedKey))).isTrue();
            }
            status.setRollbackOnly();
        }));
        assertThat(jdbc.sql("SELECT count(*) FROM product_image WHERE id = :id")
                .param("id", imageId).query(Long.class).single()).isEqualTo(1L);
        for (ImageVariant variant : ImageVariant.values()) {
            assertThat(objectStorage.existsPublic(variant.keyFor(committedKey))).isTrue();
        }

        // Delete inside a committed transaction: files remain until afterCommit, then are removed.
        runAsCatalogAdmin(() -> transactionTemplate.executeWithoutResult(status -> {
            productService.deleteImage(productId, imageId);
            for (ImageVariant variant : ImageVariant.values()) {
                assertThat(objectStorage.existsPublic(variant.keyFor(committedKey))).isTrue();
            }
        }));
        assertThat(jdbc.sql("SELECT count(*) FROM product_image WHERE id = :id")
                .param("id", imageId).query(Long.class).single()).isZero();
        for (ImageVariant variant : ImageVariant.values()) {
            assertThat(objectStorage.existsPublic(variant.keyFor(committedKey))).isFalse();
        }
    }

    private void deactivateVariantConcurrently(
            UUID productId,
            UUID variantId,
            String sku,
            CountDownLatch ready,
            CountDownLatch start,
            AtomicInteger succeeded,
            List<Throwable> failures) {
        try {
            runAsCatalogAdmin(() -> {
                ready.countDown();
                try {
                    if (!start.await(5, TimeUnit.SECONDS)) {
                        throw new AssertionError("Timed out waiting for start latch");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(ex);
                }
                productService.updateVariant(productId, variantId, new UpdateProductVariantRequest(
                        sku, null, Map.of(), new BigDecimal("50.00"), null, 200, 5, 10, 15, false, 0L));
                succeeded.incrementAndGet();
            });
        } catch (Throwable ex) {
            failures.add(ex);
        }
    }

    private static void runAsCatalogAdmin(Runnable action) {
        var auth = new UsernamePasswordAuthenticationToken(EMAIL, "n/a", List.of(
                new SimpleGrantedAuthority(AdminRole.OPERATOR.authority()),
                new SimpleGrantedAuthority(AdminModule.CATALOG.authority())));
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            action.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void assertAppendOnly(String table, String sql, UUID id) {
        assertThatThrownBy(() -> {
            var stmt = jdbc.sql(sql);
            if (id != null) {
                stmt = stmt.param("id", id);
            }
            stmt.update();
        }).isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
        assertThat(table).isNotBlank();
    }

    private UUID createCategory(String slug, boolean active) {
        MvcTestResult res = post(CATEGORIES_URL, """
                {"name":"%s","slug":"%s","displayOrder":0,"active":%s}
                """.formatted(slug, slug, active));
        assertThat(res).hasStatus(201);
        return UUID.fromString(readJson(res, "$.id"));
    }

    private UUID uploadValidImage(UUID productId, String filename, String altText) throws IOException {
        MockMultipartFile file = new MockMultipartFile("file", filename, "image/png", validPngBytes());
        MvcTestResult res = mvc.post().uri(URL + "/{productId}/images?altText={altText}", productId, altText)
                .with(CATALOG).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .multipart().file(file)
                .exchange();
        assertThat(res).hasStatus(201);
        return UUID.fromString(readJson(res, "$.id"));
    }

    private static byte[] validPngBytes() throws IOException {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = img.createGraphics();
        graphics.setColor(Color.BLUE);
        graphics.fillRect(0, 0, 16, 16);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private MvcTestResult post(String uri, String body) {
        return mvc.post().uri(uri).with(CATALOG).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult put(String uri, String body) {
        return mvc.put().uri(uri).with(CATALOG).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult patch(String uri, String body) {
        return mvc.patch().uri(uri).with(CATALOG).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static String readJson(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (Exception ex) {
            throw new AssertionError("Failed to read JSON path " + path, ex);
        }
    }
}
