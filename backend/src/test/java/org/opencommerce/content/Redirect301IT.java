package org.opencommerce.content;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.content.entity.Redirect301;
import org.opencommerce.content.repository.Redirect301Repository;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.shared.persistence.AuditRevision;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class Redirect301IT {

    private static final String PROBLEM_PREFIX = "https://open-commerce.dev/problems/";
    private static final String CSRF_COOKIE = "XSRF-TOKEN";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    Redirect301Repository repository;

    @Autowired
    EntityManager entityManager;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM redirect_301_aud").update();
        jdbc.sql("DELETE FROM audit_revision").update();
        jdbc.sql("DELETE FROM redirect_301").update();
    }

    @Test
    void adminCrudAndAuditTrailWithAuthenticatedActor() {
        var adminUser = user("content-admin@example.com").authorities(
                new SimpleGrantedAuthority(AdminRole.ADMIN.authority()),
                new SimpleGrantedAuthority(AdminModule.CONTENT.authority()));
        String csrfToken = csrfToken();

        MvcTestResult created = mockMvc.post().uri("/api/admin/redirects")
                .with(adminUser)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourcePath":"/old-shirt/","targetPath":"/products/shirt/?utm=legacy","active":true}
                        """)
                .exchange();

        assertThat(created).hasStatus(201).bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.sourcePath").isEqualTo("/old-shirt");
            assertThat(json).extractingPath("$.targetPath").isEqualTo("/products/shirt?utm=legacy");
            assertThat(json).extractingPath("$.hitCount").isEqualTo(0);
            assertThat(json).extractingPath("$.active").isEqualTo(true);
        });

        UUID id = repository.findAll().getFirst().getId();

        assertThat(mockMvc.put().uri("/api/admin/redirects/{id}", id)
                .with(adminUser)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourcePath":"/old-shirt","targetPath":"/products/shirt-v2","active":true}
                        """))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.targetPath").isEqualTo("/products/shirt-v2");

        assertThat(mockMvc.patch().uri("/api/admin/redirects/{id}/status", id)
                .with(adminUser)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"active":false}
                        """))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.active").isEqualTo(false);

        assertThat(mockMvc.get().uri("/api/admin/redirects")
                .param("search", "shirt-v2")
                .param("active", "false")
                .with(adminUser))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.length()").isEqualTo(1);

        transactions.executeWithoutResult(status -> {
            AuditReader reader = AuditReaderFactory.get(entityManager);
            List<Number> revisions = reader.getRevisions(Redirect301.class, id);
            assertThat(revisions).hasSize(3);
            AuditRevision latest = reader.findRevision(AuditRevision.class, revisions.getLast());
            assertThat(latest.getChangedBy()).isEqualTo("content-admin@example.com");
        });
    }

    @Test
    void enforcesAuthModuleAndCsrfRules() {
        assertThat(mockMvc.get().uri("/api/admin/redirects"))
                .hasStatus(401)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);

        var managerNoContent = user("m@example.com").authorities(
                new SimpleGrantedAuthority(AdminRole.MANAGER.authority()),
                new SimpleGrantedAuthority(AdminModule.CATALOG.authority()));
        assertThat(mockMvc.get().uri("/api/admin/redirects").with(managerNoContent))
                .hasStatus(403)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");

        var operatorWithContent = user("op@example.com").authorities(
                new SimpleGrantedAuthority(AdminRole.OPERATOR.authority()),
                new SimpleGrantedAuthority(AdminModule.CONTENT.authority()));
        assertThat(mockMvc.get().uri("/api/admin/redirects").with(operatorWithContent))
                .hasStatusOk();

        assertThat(mockMvc.post().uri("/api/admin/redirects")
                .with(operatorWithContent)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourcePath":"/a","targetPath":"/b"}
                        """))
                .hasStatus(403);

        String csrfToken = csrfToken();
        assertThat(mockMvc.post().uri("/api/admin/redirects")
                .with(operatorWithContent)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourcePath":"/a","targetPath":"/b"}
                        """))
                .hasStatus(201);
    }

    @Test
    void rejectsOpenRedirectDuplicateLoopAndChain() {
        var adminUser = user("admin@example.com").authorities(
                new SimpleGrantedAuthority(AdminRole.ADMIN.authority()),
                new SimpleGrantedAuthority(AdminModule.CONTENT.authority()));
        String csrfToken = csrfToken();

        assertThat(mockMvc.post().uri("/api/admin/redirects")
                .with(adminUser)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourcePath":"/old","targetPath":"//evil.example/x"}
                        """))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "invalid-redirect-path");

        assertThat(mockMvc.post().uri("/api/admin/redirects")
                .with(adminUser)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourcePath":"/a","targetPath":"/b"}
                        """))
                .hasStatus(201);

        assertThat(mockMvc.post().uri("/api/admin/redirects")
                .with(adminUser)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourcePath":"/a","targetPath":"/c"}
                        """))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "redirect-source-duplicate");

        assertThat(mockMvc.post().uri("/api/admin/redirects")
                .with(adminUser)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourcePath":"/b","targetPath":"/a"}
                        """))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "redirect-loop");

        assertThat(mockMvc.post().uri("/api/admin/redirects")
                .with(adminUser)
                .cookie(new Cookie(CSRF_COOKIE, csrfToken)).header(CSRF_HEADER, csrfToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourcePath":"/b","targetPath":"/c"}
                        """))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "redirect-chain");

        assertThat(mockMvc.get().uri("/api/admin/redirects/{id}", UUID.randomUUID()).with(adminUser))
                .hasStatus(404)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "redirect-not-found");
    }

    @Test
    void storeEndpointListsOnlyActiveAndIncrementsHitAsynchronouslyWithoutAuditing() throws InterruptedException {
        Redirect301 active = repository.saveAndFlush(new Redirect301("/legacy", "/modern", true));
        Redirect301 inactive = repository.saveAndFlush(new Redirect301("/disabled", "/modern", false));

        int revisionsBefore = transactions.execute(status ->
                AuditReaderFactory.get(entityManager).getRevisions(Redirect301.class, active.getId()).size());

        MvcTestResult list = mockMvc.get().uri("/api/store/redirects").exchange();
        assertThat(list).hasStatusOk();
        assertThat(list.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("public", "max-age=30");
        assertThat(list).bodyJson().extractingPath("$.length()").isEqualTo(1);
        assertThat(list).bodyJson().extractingPath("$[0].sourcePath").isEqualTo("/legacy");

        // No CSRF token required for store hit endpoint.
        assertThat(mockMvc.post().uri("/api/store/redirects/{id}/hit", active.getId())).hasStatus(202);
        assertThat(mockMvc.post().uri("/api/store/redirects/{id}/hit", inactive.getId())).hasStatus(202);
        assertThat(mockMvc.post().uri("/api/store/redirects/{id}/hit", UUID.randomUUID())).hasStatus(202);

        awaitHitCount(active.getId(), 1L, Duration.ofSeconds(5));
        assertThat(repository.findById(inactive.getId()).orElseThrow().getHitCount()).isZero();

        int revisionsAfter = transactions.execute(status ->
                AuditReaderFactory.get(entityManager).getRevisions(Redirect301.class, active.getId()).size());
        assertThat(revisionsAfter).isEqualTo(revisionsBefore);
    }

    @Test
    void databaseEnforcesCheckConstraints() {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO redirect_301 (id, created_at, updated_at, version, source_path, target_path, hit_count, active)
                VALUES (:id, :now, :now, 0, '/ok', '//evil.example', 0, true)
                """)
                .param("id", id)
                .param("now", java.sql.Timestamp.from(now))
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO redirect_301 (id, created_at, updated_at, version, source_path, target_path, hit_count, active)
                VALUES (:id, :now, :now, 0, '/ok', '/dest', -1, true)
                """)
                .param("id", id)
                .param("now", java.sql.Timestamp.from(now))
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO redirect_301 (id, created_at, updated_at, version, source_path, target_path, hit_count, active)
                VALUES (:id, :now, :now, 0, '/same', '/same', 0, true)
                """)
                .param("id", id)
                .param("now", java.sql.Timestamp.from(now))
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private String csrfToken() {
        return mockMvc.get().uri("/api/admin/auth/session").exchange().getResponse().getCookie(CSRF_COOKIE).getValue();
    }

    private void awaitHitCount(UUID id, long expected, Duration timeout) throws InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            long current = repository.findById(id).orElseThrow().getHitCount();
            if (current == expected) {
                return;
            }
            Thread.sleep(50);
        }
        assertThat(repository.findById(id).orElseThrow().getHitCount()).isEqualTo(expected);
    }
}
