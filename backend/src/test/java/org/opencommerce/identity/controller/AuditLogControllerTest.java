package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.config.PasswordEncoderConfig;
import org.opencommerce.identity.config.SecurityConfig;
import org.opencommerce.identity.dto.AuditLogEntryResponse;
import org.opencommerce.identity.dto.AuditLogPageResponse;
import org.opencommerce.identity.dto.AuditLogSearch;
import org.opencommerce.identity.service.AdminUserDetailsService;
import org.opencommerce.identity.service.AuditLogService;
import org.opencommerce.shared.persistence.FieldChange;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(AuditLogController.class)
@Import({SecurityConfig.class, PasswordEncoderConfig.class})
class AuditLogControllerTest {

    @Autowired
    MockMvcTester mockMvc;

    @MockitoBean
    AuditLogService auditLogService;

    @MockitoBean
    AdminUserDetailsService adminUserDetailsService;

    @Test
    void anonymousGets401() {
        assertThat(mockMvc.get().uri("/api/admin/audit")).hasStatus(401);
        verifyNoInteractions(auditLogService);
    }

    @Test
    void withoutTheAuditModuleGets403() {
        assertThat(mockMvc.get().uri("/api/admin/audit").with(signedIn(AdminRole.MANAGER, AdminModule.ORDERS)))
                .hasStatus(403)
                .bodyJson().extractingPath("$.type").asString().endsWith("/forbidden");
        verifyNoInteractions(auditLogService);
    }

    @Test
    void anyRoleWithTheAuditModuleCanSearch() {
        when(auditLogService.search(any(), anyInt(), anyInt()))
                .thenReturn(new AuditLogPageResponse(List.of(), 0, 20, 0, 0));

        assertThat(mockMvc.get().uri("/api/admin/audit").with(signedIn(AdminRole.ADMIN, AdminModule.AUDIT)))
                .hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/audit").with(signedIn(AdminRole.OPERATOR, AdminModule.AUDIT)))
                .hasStatusOk();
    }

    @Test
    void passesFiltersAndPagingToTheService() {
        UUID entityId = UUID.randomUUID();
        UUID entryId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        Instant occurredAt = Instant.parse("2026-12-20T10:15:30Z");
        when(auditLogService.search(any(), eq(2), eq(10))).thenReturn(new AuditLogPageResponse(
                List.of(new AuditLogEntryResponse(entryId, occurredAt, "UPDATE_PRODUCT", "Product", entityId,
                        authorId, "Ana", "ana@example.com", List.of(new FieldChange("price", "10.00", "12.00")))),
                2, 10, 21, 3));

        assertThat(mockMvc.get().uri("/api/admin/audit")
                .param("author", "ana")
                .param("entityType", "Product")
                .param("entityId", entityId.toString())
                .param("action", "UPDATE_PRODUCT")
                .param("from", "2026-12-01T00:00:00Z")
                .param("to", "2026-12-31T00:00:00Z")
                .param("page", "2")
                .param("size", "10")
                .with(signedIn(AdminRole.ADMIN, AdminModule.AUDIT)))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.totalItems").isEqualTo(21);
                    assertThat(json).extractingPath("$.totalPages").isEqualTo(3);
                    assertThat(json).extractingPath("$.items[0].authorEmail").isEqualTo("ana@example.com");
                    assertThat(json).extractingPath("$.items[0].changes[0].field").isEqualTo("price");
                    assertThat(json).extractingPath("$.items[0].changes[0].before").isEqualTo("10.00");
                    assertThat(json).extractingPath("$.items[0].changes[0].after").isEqualTo("12.00");
                });

        verify(auditLogService).search(new AuditLogSearch("ana", "Product", entityId, "UPDATE_PRODUCT",
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-31T00:00:00Z")), 2, 10);
    }

    @Test
    void rejectsInvalidPaging() {
        assertThat(mockMvc.get().uri("/api/admin/audit").param("size", "101")
                .with(signedIn(AdminRole.ADMIN, AdminModule.AUDIT)))
                .hasStatus(400);
        assertThat(mockMvc.get().uri("/api/admin/audit").param("page", "-1")
                .with(signedIn(AdminRole.ADMIN, AdminModule.AUDIT)))
                .hasStatus(400);
        verifyNoInteractions(auditLogService);
    }

    private static RequestPostProcessor signedIn(AdminRole role, AdminModule module) {
        return user("someone@example.com").authorities(
                new SimpleGrantedAuthority(role.authority()), new SimpleGrantedAuthority(module.authority()));
    }
}
