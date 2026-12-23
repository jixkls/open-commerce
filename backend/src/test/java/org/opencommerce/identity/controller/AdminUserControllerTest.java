package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.config.PasswordEncoderConfig;
import org.opencommerce.identity.config.SecurityConfig;
import org.opencommerce.identity.service.AdminUserDetailsService;
import org.opencommerce.identity.service.AdminUserHistoryService;
import org.opencommerce.shared.error.NotFoundException;
import org.opencommerce.shared.persistence.EntityRevision;
import org.opencommerce.shared.persistence.FieldChange;
import org.opencommerce.shared.persistence.RevisionKind;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@WebMvcTest(AdminUserController.class)
@Import({SecurityConfig.class, PasswordEncoderConfig.class})
class AdminUserControllerTest {

    @Autowired
    MockMvcTester mockMvc;

    @MockitoBean
    AdminUserHistoryService adminUserHistoryService;

    @MockitoBean
    AdminUserDetailsService adminUserDetailsService;

    @Test
    void operatorGets403AndAnonymousGets401() {
        String uri = "/api/admin/users/" + UUID.randomUUID() + "/history";

        assertThat(mockMvc.get().uri(uri)).hasStatus(401);
        assertThat(mockMvc.get().uri(uri).with(user("op@example.com").roles("OPERATOR"))).hasStatus(403);
        verifyNoInteractions(adminUserHistoryService);
    }

    @Test
    void returnsTheHistory() {
        UUID id = UUID.randomUUID();
        when(adminUserHistoryService.history(id)).thenReturn(List.of(
                new EntityRevision(7, Instant.parse("2026-12-20T10:15:30Z"), "owner@example.com",
                        RevisionKind.UPDATED, List.of(new FieldChange("role", "OPERATOR", "ADMIN"))),
                new EntityRevision(3, Instant.parse("2026-12-19T09:00:00Z"), "system",
                        RevisionKind.CREATED, List.of(new FieldChange("role", null, "OPERATOR")))));

        assertThat(mockMvc.get().uri("/api/admin/users/" + id + "/history")
                .with(user("owner@example.com").roles("OWNER")))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$[0].revision").isEqualTo(7);
                    assertThat(json).extractingPath("$[0].kind").isEqualTo("UPDATED");
                    assertThat(json).extractingPath("$[0].changedBy").isEqualTo("owner@example.com");
                    assertThat(json).extractingPath("$[0].changes[0].before").isEqualTo("OPERATOR");
                    assertThat(json).extractingPath("$[1].kind").isEqualTo("CREATED");
                });
    }

    @Test
    void unknownUserGets404() {
        UUID id = UUID.randomUUID();
        when(adminUserHistoryService.history(id))
                .thenThrow(new NotFoundException("admin-user-not-found", "Admin user not found"));

        assertThat(mockMvc.get().uri("/api/admin/users/" + id + "/history")
                .with(user("admin@example.com").roles("ADMIN")))
                .hasStatus(404)
                .bodyJson().extractingPath("$.type").asString().endsWith("/admin-user-not-found");
    }
}
