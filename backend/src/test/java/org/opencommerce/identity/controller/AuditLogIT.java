package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.AdminAuditLog;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.AdminUserFixtures;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuditLogIT {

    private static final String ADMIN_EMAIL = "audit-admin@example.com";

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    AdminAuditLog adminAuditLog;

    @Autowired
    AdminUserRepository adminUserRepository;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcClient jdbc;

    AdminUser admin;

    @BeforeEach
    void createAdmin() {
        admin = AdminUserFixtures.ensure(adminUserRepository,
                new AdminUser("Audit Admin", ADMIN_EMAIL, "hash", AdminRole.ADMIN));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void recordStoresSignedInAdminActionAndStates() {
        signIn();
        UUID productId = UUID.randomUUID();

        transactions.executeWithoutResult(status -> adminAuditLog.record("UPDATE_PRODUCT", "Product", productId,
                Map.of("price", "10.00"), Map.of("price", "12.00")));

        Map<String, Object> row = jdbc.sql("""
                        SELECT admin_user_id, action, entity_type, before_state ->> 'price' AS before_price,
                               after_state ->> 'price' AS after_price, occurred_at
                        FROM audit_log WHERE entity_id = :id
                        """)
                .param("id", productId)
                .query()
                .singleRow();
        assertThat(row)
                .containsEntry("admin_user_id", admin.getId())
                .containsEntry("action", "UPDATE_PRODUCT")
                .containsEntry("entity_type", "Product")
                .containsEntry("before_price", "10.00")
                .containsEntry("after_price", "12.00");
        assertThat(row.get("occurred_at")).isNotNull();
    }

    @Test
    void recordRollsBackWithTheCallerTransaction() {
        signIn();
        UUID productId = UUID.randomUUID();

        transactions.executeWithoutResult(status -> {
            adminAuditLog.record("UPDATE_PRODUCT", "Product", productId, null, Map.of("price", "1.00"));
            status.setRollbackOnly();
        });

        assertThat(entriesFor(productId)).isZero();
    }

    @Test
    void recordOutsideATransactionFails() {
        signIn();

        assertThatThrownBy(() -> adminAuditLog.record("UPDATE_PRODUCT", "Product", UUID.randomUUID(), null, null))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void recordWithoutSignedInAdminFails() {
        UUID productId = UUID.randomUUID();

        assertThatThrownBy(() -> transactions.executeWithoutResult(status ->
                adminAuditLog.record("UPDATE_PRODUCT", "Product", productId, null, null)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(entriesFor(productId)).isZero();
    }

    @Test
    void auditLogRejectsUpdateDeleteAndTruncate() {
        signIn();
        UUID productId = UUID.randomUUID();
        transactions.executeWithoutResult(status ->
                adminAuditLog.record("UPDATE_PRODUCT", "Product", productId, null, null));

        assertAppendOnly("UPDATE audit_log SET action = 'TAMPERED' WHERE entity_id = '" + productId + "'");
        assertAppendOnly("DELETE FROM audit_log WHERE entity_id = '" + productId + "'");
        assertAppendOnly("TRUNCATE audit_log");
        assertThat(entriesFor(productId)).isEqualTo(1);
    }

    @Test
    void searchReturnsEntriesNewestFirstAndAppliesFilters() {
        signIn();
        UUID productId = UUID.randomUUID();
        transactions.executeWithoutResult(status -> adminAuditLog.record("CREATE_PRODUCT", "Product", productId,
                null, Map.of("price", "10.00")));
        transactions.executeWithoutResult(status -> adminAuditLog.record("UPDATE_PRODUCT", "Product", productId,
                Map.of("price", "10.00"), Map.of("price", "12.00")));

        assertThat(search("entityId", productId.toString()))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.totalItems").isEqualTo(2);
                    assertThat(json).extractingPath("$.items[0].action").isEqualTo("UPDATE_PRODUCT");
                    assertThat(json).extractingPath("$.items[0].authorEmail").isEqualTo(ADMIN_EMAIL);
                    assertThat(json).extractingPath("$.items[0].authorName").isEqualTo("Audit Admin");
                    assertThat(json).extractingPath("$.items[0].changes[0].before").isEqualTo("10.00");
                    assertThat(json).extractingPath("$.items[0].changes[0].after").isEqualTo("12.00");
                    assertThat(json).extractingPath("$.items[1].action").isEqualTo("CREATE_PRODUCT");
                    assertThat(json).extractingPath("$.items[1].changes[0].before").isNull();
                });
        assertThat(search("entityId", productId.toString(), "action", "CREATE_PRODUCT"))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(1);
        assertThat(search("entityId", productId.toString(), "action", " create_product "))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(1);
        assertThat(search("entityId", productId.toString(), "entityType", "Product"))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(2);
        assertThat(search("entityId", productId.toString(), "entityType", "product"))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(search("entityId", productId.toString(), "entityType", "Order"))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(search("entityId", productId.toString(), "author", "AUDIT-ADMIN"))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(2);
        assertThat(search("entityId", productId.toString(), "author", "someone-else"))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(search("entityId", productId.toString(), "from", "2999-01-01T00:00:00Z"))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(search("entityId", productId.toString(), "size", "1"))
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.items.length()").isEqualTo(1);
                    assertThat(json).extractingPath("$.totalPages").isEqualTo(2);
                });
    }

    @Test
    void userWithoutTheAuditModuleCannotSearch() {
        assertThat(mockMvc.get().uri("/api/admin/audit").with(user("op@example.com").authorities(
                new SimpleGrantedAuthority(AdminRole.OPERATOR.authority()),
                new SimpleGrantedAuthority(AdminModule.ORDERS.authority()))))
                .hasStatus(403);
    }

    private void signIn() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(ADMIN_EMAIL, null, List.of()));
    }

    private MvcTestResult search(String... params) {
        var request = mockMvc.get().uri("/api/admin/audit").with(user(ADMIN_EMAIL).authorities(
                new SimpleGrantedAuthority(AdminRole.ADMIN.authority()),
                new SimpleGrantedAuthority(AdminModule.AUDIT.authority())));
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return request.exchange();
    }

    private long entriesFor(UUID entityId) {
        return jdbc.sql("SELECT count(*) FROM audit_log WHERE entity_id = :id").param("id", entityId)
                .query(Long.class).single();
    }

    private void assertAppendOnly(String statement) {
        assertThatThrownBy(() -> jdbc.sql(statement).update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
    }
}
