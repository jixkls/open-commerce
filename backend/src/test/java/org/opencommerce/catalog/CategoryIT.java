package org.opencommerce.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.AdminUserFixtures;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CategoryIT {

    private static final String URL = "/api/admin/categories";
    private static final String EMAIL = "catalog@example.com";
    private static final RequestPostProcessor CATALOG = user(EMAIL).authorities(
            new SimpleGrantedAuthority(AdminRole.OPERATOR.authority()),
            new SimpleGrantedAuthority(AdminModule.CATALOG.authority()));

    @Autowired
    MockMvcTester mvc;

    @Autowired
    CategoryRepository categories;

    @Autowired
    AdminUserRepository users;

    @Autowired
    JdbcClient jdbc;

    private Cookie csrf;

    @BeforeEach
    void setUp() {
        AdminUserFixtures.ensure(users, new AdminUser("Catalog", EMAIL, "hash", AdminRole.OPERATOR, Set.of(AdminModule.CATALOG)));
        csrf = mvc.get().uri("/api/admin/auth/session").exchange().getResponse().getCookie("XSRF-TOKEN");
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM category").update();
    }

    @Test
    void editsAndDeactivatesWithoutDeletingHistory() {
        UUID root = create("clothes", null);
        UUID child = create("shirts", root);
        String update = """
                {"name":"T-shirts","slug":"shirts","displayOrder":2,"active":false,
                 "seoTitle":"Shop shirts","seoDescription":"Cotton","parentId":"%s","version":0}
                """.formatted(root);
        assertThat(write(child, update)).hasStatusOk().bodyJson()
                .extractingPath("$.version").isEqualTo(1);
        assertThat(write(child, update)).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/category-conflict");
        assertThat(write(child, body("shirts", null, 1L))).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.active").isEqualTo(true);
            assertThat(json).extractingPath("$.version").isEqualTo(2);
        });
        assertThat(write(child, body("shirts", null, 2L))).hasStatusOk().bodyJson()
                .extractingPath("$.version").isEqualTo(2);
        assertThat(mvc.get().uri(URL).with(CATALOG)).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$[0].version").isEqualTo(0);
            assertThat(json).extractingPath("$[1].parentId").isNull();
            assertThat(json).extractingPath("$[1].active").isEqualTo(true);
            assertThat(json).extractingPath("$[1].seoTitle").isNull();
        });
        assertThat(mvc.get().uri(URL + "/{id}/history", child).with(CATALOG)).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    assertThat(json).extractingPath("$.length()").isEqualTo(3);
                    assertThat(json).extractingPath("$[1].changedBy").isEqualTo(EMAIL);
                    assertThat(json).extractingPath("$[1].kind").isEqualTo("UPDATED");
                    assertThat(json).extractingPath("$[1].changes[0].before").isEqualTo("shirts");
                    assertThat(json).extractingPath("$[1].changes[0].after").isEqualTo("T-shirts");
                });
        assertThat(jdbc.sql("SELECT action FROM audit_log WHERE entity_id = :id")
                .param("id", child).query(String.class).list())
                .containsExactlyInAnyOrder("CREATE_CATEGORY", "UPDATE_CATEGORY", "UPDATE_CATEGORY");
        assertThat(categories.findById(child).orElseThrow().getParentId()).isNull();
    }

    @Test
    void rejectsStaleVersionAndNormalizesBlankSeoFields() {
        String createWithBlankSeo = """
                {"name":"Shoes","slug":"shoes","displayOrder":0,"active":true,
                 "seoTitle":"   ","seoDescription":""}
                """;
        assertThat(write(null, createWithBlankSeo)).hasStatus(201).bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.seoTitle").isNull();
            assertThat(json).extractingPath("$.seoDescription").isNull();
            assertThat(json).extractingPath("$.version").isEqualTo(0);
        });
        UUID id = jdbc.sql("SELECT id FROM category WHERE slug = 'shoes'").query(UUID.class).single();

        assertThat(write(id, body("shoes", null, 0L).replace("\"name\":\"shoes\"", "\"name\":\"Footwear\"")))
                .hasStatusOk().bodyJson().extractingPath("$.version").isEqualTo(1);
        assertThat(write(id, body("shoes", null, 0L).replace("\"name\":\"shoes\"", "\"name\":\"Stale\"")))
                .hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/category-conflict");

        Category stored = categories.findById(id).orElseThrow();
        assertThat(stored.getName()).isEqualTo("Footwear");
        assertThat(stored.getSeoTitle()).isNull();
        assertThat(stored.getSeoDescription()).isNull();
    }

    @Test
    void rejectsUnknownParentsAndDirectAndIndirectCycles() {
        UUID root = create("root", null);
        UUID middle = create("middle", root);
        UUID leaf = create("leaf", middle);
        UUID unknown = UUID.randomUUID();
        assertThat(write(null, body("orphan", unknown))).hasStatus(404);
        assertThat(write(unknown, body("missing", null, 0L))).hasStatus(404);
        assertThat(mvc.get().uri(URL + "/{id}/history", unknown).with(CATALOG)).hasStatus(404);
        assertThat(write(root, body("root", unknown, 0L))).hasStatus(404);
        assertThat(write(root, body("root", root, 0L))).hasStatus(422);
        assertThat(write(root, body("root", leaf, 0L))).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/category-cycle");
        assertThat(write(leaf, body("leaf", root, 0L))).hasStatusOk();
        assertThat(categories.findById(leaf).orElseThrow().getParentId()).isEqualTo(root);
    }

    @Test
    void concurrentOppositeMovesPreventCycle() throws Exception {
        UUID first = create("first", null);
        UUID second = create("second", null);

        List<Callable<MvcTestResult>> requests = List.of(
                () -> write(first, body("first", second, 0L)),
                () -> write(second, body("second", first, 0L)));
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        List<MvcTestResult> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests.size())) {
            List<Future<MvcTestResult>> futures = requests.stream().map(request -> pool.submit(() -> {
                ready.countDown();
                start.await();
                return request.call();
            })).toList();
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<MvcTestResult> future : futures) {
                results.add(future.get(10, TimeUnit.SECONDS));
            }
        }

        assertThat(results).extracting(result -> result.getResponse().getStatus())
                .containsExactlyInAnyOrder(200, 422);
        MvcTestResult rejected = results.stream()
                .filter(result -> result.getResponse().getStatus() == 422)
                .findFirst().orElseThrow();
        assertThat(rejected).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/category-cycle");

        UUID firstParent = categories.findById(first).orElseThrow().getParentId();
        UUID secondParent = categories.findById(second).orElseThrow().getParentId();
        assertThat(
                (second.equals(firstParent) && secondParent == null)
                        || (first.equals(secondParent) && firstParent == null))
                .as("expected exactly one move to succeed without creating a cycle")
                .isTrue();
    }

    @Test
    void forbidsModifyingOrTruncatingCategoryAud() {
        UUID id = create("audited", null);
        assertThat(jdbc.sql("SELECT count(*) FROM category_aud WHERE id = :id").param("id", id)
                .query(Long.class).single()).isEqualTo(1L);

        assertThatThrownBy(() -> jdbc.sql("UPDATE category_aud SET name = 'tampered' WHERE id = :id")
                .param("id", id).update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM category_aud WHERE id = :id")
                .param("id", id).update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("TRUNCATE category_aud").update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");

        assertThat(jdbc.sql("SELECT count(*) FROM category_aud WHERE id = :id").param("id", id)
                .query(Long.class).single()).isEqualTo(1L);
    }

    @Test
    void enforcesUniqueSlugsAndValidatesInput() {
        create("one", null);
        UUID other = create("other", null);
        assertThat(write(null, body("one", other))).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/category-slug-duplicate");
        assertThat(write(other, body("one", null, 0L))).hasStatus(422);
        assertThat(write(null, body("Bad slug", null))).hasStatus(400);
        assertThat(write(null, """
                {"name":"Test","slug":"test","displayOrder":-1,"active":true}
                """)).hasStatus(400);
        assertThat(write(other, body("other", null))).hasStatus(400);
    }

    @Test
    void requiresLoginCatalogAccessAndCsrf() {
        UUID existing = create("existing", null);
        assertThat(mvc.get().uri(URL)).hasStatus(401);
        for (AdminRole role : AdminRole.values()) {
            assertThat(mvc.get().uri(URL).with(user(EMAIL).authorities(
                    new SimpleGrantedAuthority(role.authority()),
                    new SimpleGrantedAuthority(AdminModule.CATALOG.authority())))).hasStatusOk();
        }
        assertThat(mvc.get().uri(URL).with(user("other"))).hasStatus(403);
        assertThat(mvc.get().uri(URL + "/{id}/history", existing).with(user("other"))).hasStatus(403);

        for (AdminRole role : List.of(AdminRole.OPERATOR, AdminRole.MANAGER)) {
            RequestPostProcessor ordersOnly = user(EMAIL).authorities(
                    new SimpleGrantedAuthority(role.authority()),
                    new SimpleGrantedAuthority(AdminModule.ORDERS.authority()));
            assertThat(mvc.get().uri(URL).with(ordersOnly)).hasStatus(403);
            assertThat(mvc.get().uri(URL + "/{id}/history", existing).with(ordersOnly)).hasStatus(403);
            assertThat(mvc.post().uri(URL).with(ordersOnly).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                    .contentType(MediaType.APPLICATION_JSON).content(body("denied", null))).hasStatus(403);
            assertThat(mvc.put().uri(URL + "/{id}", existing).with(ordersOnly).cookie(csrf)
                    .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                    .content(body("denied", null, 0L))).hasStatus(403);
        }

        assertThat(mvc.post().uri(URL).with(CATALOG).contentType(MediaType.APPLICATION_JSON)
                .content(body("test", null))).hasStatus(403);
    }

    private UUID create(String slug, UUID parentId) {
        assertThat(write(null, body(slug, parentId))).hasStatus(201);
        return jdbc.sql("SELECT id FROM category WHERE slug = :slug").param("slug", slug).query(UUID.class).single();
    }

    private String body(String slug, UUID parentId) {
        return """
                {"name":"%s","slug":"%s","displayOrder":0,"active":true,"parentId":%s}
                """.formatted(slug, slug, parentId == null ? "null" : "\"" + parentId + "\"");
    }

    private String body(String slug, UUID parentId, long version) {
        return """
                {"name":"%s","slug":"%s","displayOrder":0,"active":true,"parentId":%s,"version":%d}
                """.formatted(slug, slug, parentId == null ? "null" : "\"" + parentId + "\"", version);
    }

    private MvcTestResult write(UUID id, String body) {
        var request = id == null ? mvc.post().uri(URL) : mvc.put().uri(URL + "/{id}", id);
        return request.with(CATALOG).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
