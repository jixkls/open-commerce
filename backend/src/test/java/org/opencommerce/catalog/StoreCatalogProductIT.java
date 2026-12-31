package org.opencommerce.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductImage;
import org.opencommerce.catalog.entity.ProductStatus;
import org.opencommerce.catalog.entity.ProductVariant;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.opencommerce.catalog.repository.ProductImageRepository;
import org.opencommerce.catalog.repository.ProductRepository;
import org.opencommerce.catalog.repository.ProductVariantRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StoreCatalogProductIT {

    private static final String URL = "/api/store/products";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    CategoryRepository categories;

    @Autowired
    ProductRepository products;

    @Autowired
    ProductVariantRepository variants;

    @Autowired
    ProductImageRepository images;

    @Autowired
    JdbcClient jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM product_image").update();
        jdbc.sql("DELETE FROM product_variant").update();
        jdbc.sql("DELETE FROM product_category").update();
        jdbc.sql("DELETE FROM product").update();
        jdbc.sql("DELETE FROM category").update();
    }

    @Test
    void excludesDraftArchivedInactiveCategoryOrphanCategoryAndNonSellableProductsEverywhere() {
        UUID activeRoot = saveCategory(null, "Clothes", "clothes", 0, true);
        UUID inactiveRoot = saveCategory(null, "Hidden", "hidden", 1, false);
        UUID orphanChild = saveCategory(inactiveRoot, "Orphan", "orphan", 0, true);

        UUID visible = saveProduct(activeRoot, Set.of(), "Visible Shirt", "visible-shirt", ProductStatus.ACTIVE,
                Instant.parse("2026-12-20T10:00:00Z"));
        saveVariant(visible, "VIS-1", new BigDecimal("89.90"), new BigDecimal("119.90"), true);
        saveImage(visible, "products/visible/1", 0, "Front");

        UUID draft = saveProduct(activeRoot, Set.of(), "Draft Shirt", "draft-shirt", ProductStatus.DRAFT,
                Instant.parse("2026-12-21T10:00:00Z"));
        saveVariant(draft, "DRF-1", new BigDecimal("50.00"), null, true);

        UUID archived = saveProduct(activeRoot, Set.of(), "Archived Shirt", "archived-shirt", ProductStatus.ARCHIVED,
                Instant.parse("2026-12-22T10:00:00Z"));
        saveVariant(archived, "ARC-1", new BigDecimal("50.00"), null, true);

        UUID inactiveCatProduct = saveProduct(inactiveRoot, Set.of(), "Hidden Shirt", "hidden-shirt",
                ProductStatus.ACTIVE, Instant.parse("2026-12-23T10:00:00Z"));
        saveVariant(inactiveCatProduct, "HID-1", new BigDecimal("50.00"), null, true);

        UUID orphanCatProduct = saveProduct(orphanChild, Set.of(), "Orphan Shirt", "orphan-shirt",
                ProductStatus.ACTIVE, Instant.parse("2026-12-24T10:00:00Z"));
        saveVariant(orphanCatProduct, "ORP-1", new BigDecimal("50.00"), null, true);

        UUID noActiveVariant = saveProduct(activeRoot, Set.of(), "Inactive Variant Shirt", "inactive-variant-shirt",
                ProductStatus.ACTIVE, Instant.parse("2026-12-25T10:00:00Z"));
        saveVariant(noActiveVariant, "INV-1", new BigDecimal("50.00"), null, false);

        UUID unpricedVariant = saveProduct(activeRoot, Set.of(), "Unpriced Shirt", "unpriced-shirt",
                ProductStatus.ACTIVE, Instant.parse("2026-12-26T10:00:00Z"));
        saveVariant(unpricedVariant, "UNP-1", null, null, true);

        assertThat(mvc.get().uri(URL))
                .hasStatusOk()
                .headers().hasValue("Cache-Control", "max-age=30, public");

        assertThat(mvc.get().uri(URL)).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.totalItems").isEqualTo(1);
            assertThat(json).extractingPath("$.items.length()").isEqualTo(1);
            assertThat(json).extractingPath("$.items[0].slug").isEqualTo("visible-shirt");
            assertThat(json).extractingPath("$.items[0].inStock").isEqualTo(true);
            assertThat(json).extractingPath("$.items[0].primaryImage.altText").isEqualTo("Front");
        });

        for (String hiddenSlug : new String[] {
                "draft-shirt", "archived-shirt", "hidden-shirt", "orphan-shirt",
                "inactive-variant-shirt", "unpriced-shirt", "does-not-exist"
        }) {
            assertThat(mvc.get().uri(URL + "/{slug}", hiddenSlug))
                    .hasStatus(404)
                    .bodyJson()
                    .extractingPath("$.type")
                    .isEqualTo("https://open-commerce.dev/problems/product-not-found");
        }
    }

    @Test
    void combinesCategorySubtreeExtraCategorySearchPriceAndInStockFilters() {
        UUID clothes = saveCategory(null, "Clothes", "clothes", 0, true);
        UUID shirts = saveCategory(clothes, "Shirts", "shirts", 0, true);
        UUID featured = saveCategory(null, "Featured", "featured", 1, true);

        UUID polo = saveProduct(shirts, Set.of(featured), "Blue Polo Shirt", "blue-polo-shirt", ProductStatus.ACTIVE,
                Instant.parse("2026-12-20T10:00:00Z"));
        saveVariant(polo, "POLO-S", new BigDecimal("70.00"), null, true);
        saveVariant(polo, "POLO-L", new BigDecimal("120.00"), null, true);

        UUID jacket = saveProduct(clothes, Set.of(), "Blue Winter Jacket", "blue-winter-jacket", ProductStatus.ACTIVE,
                Instant.parse("2026-12-21T10:00:00Z"));
        saveVariant(jacket, "JACK-1", new BigDecimal("250.00"), null, true);

        UUID extraOnly = saveProduct(featured, Set.of(shirts), "Red Cap", "red-cap", ProductStatus.ACTIVE,
                Instant.parse("2026-12-22T10:00:00Z"));
        saveVariant(extraOnly, "CAP-1", new BigDecimal("60.00"), null, true);

        // Parent category includes child subtree products and extraCategoryIds products.
        assertThat(mvc.get().uri(URL + "?category=clothes&sort=NAME_ASC"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.totalItems").isEqualTo(3);
                    assertThat(json).extractingPath("$.items[0].slug").isEqualTo("blue-polo-shirt");
                    assertThat(json).extractingPath("$.items[1].slug").isEqualTo("blue-winter-jacket");
                    assertThat(json).extractingPath("$.items[2].slug").isEqualTo("red-cap");
                });

        // Combined filters: category + search + minPrice + maxPrice + inStock.
        assertThat(mvc.get().uri(URL + "?category=clothes&search=blue&minPrice=65&maxPrice=150&inStock=true"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.totalItems").isEqualTo(1);
                    assertThat(json).extractingPath("$.items[0].slug").isEqualTo("blue-polo-shirt");
                });

        // Extra category filter alone matches polo.
        assertThat(mvc.get().uri(URL + "?category=featured&minPrice=65"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.totalItems").isEqualTo(1);
                    assertThat(json).extractingPath("$.items[0].slug").isEqualTo("blue-polo-shirt");
                });
    }

    @Test
    void supportsAllSortOrdersAndConsistentPagination() {
        UUID root = saveCategory(null, "Store", "store", 0, true);

        UUID alpha = saveProduct(root, Set.of(), "Alpha", "alpha", ProductStatus.ACTIVE,
                Instant.parse("2026-12-10T10:00:00Z"));
        saveVariant(alpha, "A-1", new BigDecimal("200.00"), null, true);
        // Inactive cheaper variant must NOT affect PRICE_ASC ordering or summary price range.
        saveVariant(alpha, "A-OLD", new BigDecimal("1.00"), null, false);

        UUID beta = saveProduct(root, Set.of(), "Beta", "beta", ProductStatus.ACTIVE,
                Instant.parse("2026-12-15T10:00:00Z"));
        saveVariant(beta, "B-1", new BigDecimal("50.00"), null, true);

        UUID gamma = saveProduct(root, Set.of(), "Gamma", "gamma", ProductStatus.ACTIVE,
                Instant.parse("2026-12-20T10:00:00Z"));
        saveVariant(gamma, "G-1", new BigDecimal("100.00"), null, true);

        assertThat(mvc.get().uri(URL + "?sort=NEWEST&size=2&page=0"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.totalItems").isEqualTo(3);
                    assertThat(json).extractingPath("$.totalPages").isEqualTo(2);
                    assertThat(json).extractingPath("$.items[0].slug").isEqualTo("gamma");
                    assertThat(json).extractingPath("$.items[1].slug").isEqualTo("beta");
                });

        assertThat(mvc.get().uri(URL + "?sort=NEWEST&size=2&page=1"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.totalItems").isEqualTo(3);
                    assertThat(json).extractingPath("$.totalPages").isEqualTo(2);
                    assertThat(json).extractingPath("$.items.length()").isEqualTo(1);
                    assertThat(json).extractingPath("$.items[0].slug").isEqualTo("alpha");
                });

        assertThat(mvc.get().uri(URL + "?sort=PRICE_ASC"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.items[0].slug").isEqualTo("beta");
                    assertThat(json).extractingPath("$.items[1].slug").isEqualTo("gamma");
                    assertThat(json).extractingPath("$.items[2].slug").isEqualTo("alpha");
                });

        assertThat(mvc.get().uri(URL + "?sort=PRICE_DESC"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.items[0].slug").isEqualTo("alpha");
                    assertThat(json).extractingPath("$.items[1].slug").isEqualTo("gamma");
                    assertThat(json).extractingPath("$.items[2].slug").isEqualTo("beta");
                });

        assertThat(mvc.get().uri(URL + "?sort=NAME_ASC"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.items[0].slug").isEqualTo("alpha");
                    assertThat(json).extractingPath("$.items[1].slug").isEqualTo("beta");
                    assertThat(json).extractingPath("$.items[2].slug").isEqualTo("gamma");
                });
    }

    @Test
    void returnsProductDetailWithoutFiscalFieldsOrInactiveVariants() {
        UUID clothes = saveCategory(null, "Clothes", "clothes", 0, true);
        UUID shirts = saveCategory(clothes, "Shirts", "shirts", 0, true);
        UUID productId = saveProduct(shirts, Set.of(), "Classic Shirt", "classic-shirt", ProductStatus.ACTIVE,
                Instant.parse("2026-12-20T10:00:00Z"));
        saveVariant(productId, "CS-M", new BigDecimal("119.90"), new BigDecimal("149.90"), true);
        saveVariant(productId, "CS-OLD", new BigDecimal("59.90"), null, false);
        saveImage(productId, "products/cs/1", 1, "Back");
        saveImage(productId, "products/cs/0", 0, "Front");

        assertThat(mvc.get().uri(URL + "/{slug}", "classic-shirt"))
                .hasStatusOk()
                .headers().hasValue("Cache-Control", "max-age=30, public");

        assertThat(mvc.get().uri(URL + "/{slug}", "classic-shirt"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.slug").isEqualTo("classic-shirt");
                    assertThat(json).extractingPath("$.mainCategory.slug").isEqualTo("shirts");
                    assertThat(json).extractingPath("$.breadcrumbs.length()").isEqualTo(2);
                    assertThat(json).extractingPath("$.breadcrumbs[0].slug").isEqualTo("clothes");
                    assertThat(json).extractingPath("$.breadcrumbs[1].slug").isEqualTo("shirts");
                    assertThat(json).extractingPath("$.images.length()").isEqualTo(2);
                    assertThat(json).extractingPath("$.images[0].altText").isEqualTo("Front");
                    assertThat(json).extractingPath("$.images[1].altText").isEqualTo("Back");
                    assertThat(json).extractingPath("$.variants.length()").isEqualTo(1);
                    assertThat(json).extractingPath("$.variants[0].sku").isEqualTo("CS-M");
                    assertThat(json).extractingPath("$.variants[0].inStock").isEqualTo(true);
                    assertThat(json).extractingPath("$.updatedAt").isNotNull();
                    String raw = json.getJson();
                    assertThat(raw)
                            .doesNotContain("\"ncm\"")
                            .doesNotContain("\"originCode\"")
                            .doesNotContain("\"defaultCfop\"")
                            .doesNotContain("\"cstCsosn\"")
                            .doesNotContain("\"cClassTrib\"");
                });
    }

    private UUID saveCategory(UUID parentId, String name, String slug, int displayOrder, boolean active) {
        Category category = new Category();
        category.update(parentId, name, slug, displayOrder, null, null, active);
        return categories.saveAndFlush(category).getId();
    }

    private UUID saveProduct(
            UUID mainCategoryId,
            Set<UUID> extraCategoryIds,
            String name,
            String slug,
            ProductStatus status,
            Instant createdAt) {
        Product product = new Product();
        product.updateDetails(
                mainCategoryId, extraCategoryIds, name, slug, "<p>" + name + "</p>",
                name + " SEO", name + " description", "61091000", "0", "5102", "102", "000001");
        product.changeStatus(status);
        UUID id = products.saveAndFlush(product).getId();
        jdbc.sql("UPDATE product SET created_at = :ts WHERE id = :id")
                .param("ts", Timestamp.from(createdAt))
                .param("id", id)
                .update();
        return id;
    }

    private void saveVariant(UUID productId, String sku, BigDecimal price, BigDecimal compareAtPrice, boolean active) {
        ProductVariant variant = new ProductVariant(
                productId, sku, null, "{\"size\":\"M\"}", price, compareAtPrice, 300, 10, 20, 30, active);
        variants.saveAndFlush(variant);
    }

    private void saveImage(UUID productId, String storageKey, int displayOrder, String altText) {
        images.saveAndFlush(new ProductImage(productId, storageKey, displayOrder, altText));
    }
}
