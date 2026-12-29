package org.opencommerce.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StoreCatalogCategoryIT {

    private static final String URL = "/api/store/categories";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    CategoryRepository categories;

    @Autowired
    JdbcClient jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM category").update();
    }

    @Test
    void listsActiveCategoryTreeExcludingInactiveAndOrphanedDescendants() {
        UUID clothes = save(null, "Clothes", "clothes", 1, "Clothes SEO", "All clothes", true);
        UUID accessories = save(null, "Accessories", "accessories", 0, null, null, true);
        UUID shirts = save(clothes, "Shirts", "shirts", 0, null, null, true);
        save(clothes, "Inactive Child", "inactive-child", 1, null, null, false);
        save(shirts, "T-Shirts", "t-shirts", 0, null, null, true);

        UUID inactiveRoot = save(null, "Inactive Root", "inactive-root", 2, null, null, false);
        UUID orphan = save(inactiveRoot, "Orphan", "orphan", 0, null, null, true);
        save(orphan, "Orphan Leaf", "orphan-leaf", 0, null, null, true);

        assertThat(mvc.get().uri(URL))
                .hasStatusOk()
                .headers().hasValue("Cache-Control", "max-age=30, public");

        assertThat(mvc.get().uri(URL)).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.length()").isEqualTo(2);
            assertThat(json).extractingPath("$[0].slug").isEqualTo("accessories");
            assertThat(json).extractingPath("$[0].children.length()").isEqualTo(0);
            assertThat(json).extractingPath("$[1].slug").isEqualTo("clothes");
            assertThat(json).extractingPath("$[1].seoTitle").isEqualTo("Clothes SEO");
            assertThat(json).extractingPath("$[1].seoDescription").isEqualTo("All clothes");
            assertThat(json).extractingPath("$[1].children.length()").isEqualTo(1);
            assertThat(json).extractingPath("$[1].children[0].slug").isEqualTo("shirts");
            assertThat(json).extractingPath("$[1].children[0].children[0].slug").isEqualTo("t-shirts");
            assertThat(json).extractingPath("$[1].children[0].children[0].id").isNotNull();
            assertThat(accessories).isNotNull();
        });
    }

    @Test
    void returnsCategoryDetailWithBreadcrumbsAndOnlyActiveChildren() {
        UUID clothes = save(null, "Clothes", "clothes", 0, null, null, true);
        UUID shirts = save(clothes, "Shirts", "shirts", 0, "Shirts Title", "Shirts Description", true);
        save(shirts, "Long Sleeve", "long-sleeve", 1, null, null, true);
        save(shirts, "Short Sleeve", "short-sleeve", 0, null, null, true);
        save(shirts, "Archived Style", "archived-style", 2, null, null, false);

        assertThat(mvc.get().uri(URL + "/{slug}", "shirts"))
                .hasStatusOk()
                .headers().hasValue("Cache-Control", "max-age=30, public");

        assertThat(mvc.get().uri(URL + "/{slug}", "shirts")).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.slug").isEqualTo("shirts");
            assertThat(json).extractingPath("$.seoTitle").isEqualTo("Shirts Title");
            assertThat(json).extractingPath("$.seoDescription").isEqualTo("Shirts Description");
            assertThat(json).extractingPath("$.breadcrumbs.length()").isEqualTo(2);
            assertThat(json).extractingPath("$.breadcrumbs[0].slug").isEqualTo("clothes");
            assertThat(json).extractingPath("$.breadcrumbs[1].slug").isEqualTo("shirts");
            assertThat(json).extractingPath("$.children.length()").isEqualTo(2);
            assertThat(json).extractingPath("$.children[0].slug").isEqualTo("short-sleeve");
            assertThat(json).extractingPath("$.children[1].slug").isEqualTo("long-sleeve");
        });
    }

    @Test
    void returns404ForUnknownInactiveAndOrphanedCategorySlugs() {
        UUID inactiveRoot = save(null, "Inactive Root", "inactive-root", 0, null, null, false);
        save(inactiveRoot, "Orphan", "orphan", 0, null, null, true);

        assertThat(mvc.get().uri(URL + "/{slug}", "does-not-exist")).hasStatus(404).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/category-not-found");
        assertThat(mvc.get().uri(URL + "/{slug}", "inactive-root")).hasStatus(404).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/category-not-found");
        assertThat(mvc.get().uri(URL + "/{slug}", "orphan")).hasStatus(404).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/category-not-found");
    }

    private UUID save(
            UUID parentId,
            String name,
            String slug,
            int displayOrder,
            String seoTitle,
            String seoDescription,
            boolean active) {
        Category category = new Category();
        category.update(parentId, name, slug, displayOrder, seoTitle, seoDescription, active);
        return categories.saveAndFlush(category).getId();
    }
}
