package org.opencommerce.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import jakarta.servlet.http.Cookie;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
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
                 "seoTitle":"Shop shirts","seoDescription":"Cotton","parentId":"%s"}
                """.formatted(root);
        assertThat(write(child, update)).hasStatusOk();
        assertThat(write(child, update)).hasStatusOk();
        assertThat(mvc.get().uri(URL).with(CATALOG)).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$[1].parentId").isEqualTo(root.toString());
            assertThat(json).extractingPath("$[1].active").isEqualTo(false);
            assertThat(json).extractingPath("$[1].seoTitle").isEqualTo("Shop shirts");
        });
        assertThat(mvc.get().uri(URL + "/{id}/history", child).with(CATALOG)).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    assertThat(json).extractingPath("$.length()").isEqualTo(2);
                    assertThat(json).extractingPath("$[0].changedBy").isEqualTo(EMAIL);
                    assertThat(json).extractingPath("$[0].kind").isEqualTo("UPDATED");
                    assertThat(json).extractingPath("$[0].changes[0].before").isEqualTo("shirts");
                    assertThat(json).extractingPath("$[0].changes[0].after").isEqualTo("T-shirts");
                });
        assertThat(jdbc.sql("SELECT action FROM audit_log WHERE entity_id = :id")
                .param("id", child).query(String.class).list())
                .containsExactlyInAnyOrder("CREATE_CATEGORY", "UPDATE_CATEGORY");
        assertThat(write(child, body("shirts", null))).hasStatusOk().bodyJson()
                .extractingPath("$.active").isEqualTo(true);
        assertThat(categories.findById(child).orElseThrow().getParentId()).isNull();
    }

    @Test
    void rejectsUnknownParentsAndDirectAndIndirectCycles() {
        UUID root = create("root", null);
        UUID middle = create("middle", root);
        UUID leaf = create("leaf", middle);
        assertThat(write(null, body("orphan", UUID.randomUUID()))).hasStatus(404);
        assertThat(write(root, body("root", UUID.randomUUID()))).hasStatus(404);
        assertThat(write(root, body("root", root))).hasStatus(422);
        assertThat(write(root, body("root", leaf))).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/category-cycle");
        assertThat(write(leaf, body("leaf", root))).hasStatusOk();
        assertThat(categories.findById(leaf).orElseThrow().getParentId()).isEqualTo(root);
    }

    @Test
    void enforcesUniqueSlugsAndValidatesInput() {
        create("one", null);
        UUID other = create("other", null);
        assertThat(write(null, body("one", other))).hasStatus(422).bodyJson()
                .extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/category-slug-duplicate");
        assertThat(write(other, body("one", null))).hasStatus(422);
        assertThat(write(null, body("Bad slug", null))).hasStatus(400);
        assertThat(write(null, """
                {"name":"Test","slug":"test","displayOrder":-1,"active":true}
                """)).hasStatus(400);
    }

    @Test
    void requiresLoginCatalogAccessAndCsrf() {
        assertThat(mvc.get().uri(URL)).hasStatus(401);
        for (AdminRole role : AdminRole.values()) {
            assertThat(mvc.get().uri(URL).with(user(EMAIL).authorities(
                    new SimpleGrantedAuthority(role.authority()),
                    new SimpleGrantedAuthority(AdminModule.CATALOG.authority())))).hasStatusOk();
        }
        assertThat(mvc.get().uri(URL).with(user("other"))).hasStatus(403);
        assertThat(mvc.get().uri(URL + "/{id}/history", UUID.randomUUID()).with(user("other"))).hasStatus(403);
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

    private MvcTestResult write(UUID id, String body) {
        var request = id == null ? mvc.post().uri(URL) : mvc.put().uri(URL + "/{id}", id);
        return request.with(CATALOG).cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
