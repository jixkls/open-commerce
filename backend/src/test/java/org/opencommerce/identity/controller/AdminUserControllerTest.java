package org.opencommerce.identity.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.config.PasswordEncoderConfig;
import org.opencommerce.identity.config.SecurityConfig;
import org.opencommerce.identity.dto.AdminUserDetailResponse;
import org.opencommerce.identity.dto.AdminUserPageResponse;
import org.opencommerce.identity.dto.CreateAdminUserRequest;
import org.opencommerce.identity.dto.UpdateAdminUserRequest;
import org.opencommerce.identity.service.AdminUserDetailsService;
import org.opencommerce.identity.service.AdminUserManagementService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(AdminUserController.class)
@Import({SecurityConfig.class, PasswordEncoderConfig.class})
class AdminUserControllerTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-20T10:00:00Z");

    @Autowired
    MockMvcTester mockMvc;

    @MockitoBean
    AdminUserManagementService service;

    @MockitoBean
    AdminUserDetailsService adminUserDetailsService;

    @Test
    void anonymousGets401() {
        assertThat(mockMvc.get().uri("/api/admin/users")).hasStatus(401);
        verifyNoInteractions(service);
    }

    @Test
    void operatorGets403OnAllUserManagementEndpoints() {
        UUID id = UUID.randomUUID();

        assertThat(mockMvc.get().uri("/api/admin/users").with(signedIn(AdminRole.OPERATOR))).hasStatus(403);
        assertThat(mockMvc.get().uri("/api/admin/users/{id}", id).with(signedIn(AdminRole.OPERATOR))).hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/users").with(signedIn(AdminRole.OPERATOR)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Op","email":"op@example.com","password":"strong-password-123","role":"OPERATOR","modules":[]}
                        """))
                .hasStatus(403);
        assertThat(mockMvc.put().uri("/api/admin/users/{id}", id).with(signedIn(AdminRole.OPERATOR)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Op","role":"OPERATOR","modules":[]}
                        """))
                .hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/deactivate", id)
                .with(signedIn(AdminRole.OPERATOR)).with(csrf())).hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/activate", id)
                .with(signedIn(AdminRole.OPERATOR)).with(csrf())).hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/2fa/reset", id)
                .with(signedIn(AdminRole.OPERATOR)).with(csrf())).hasStatus(403);
        verifyNoInteractions(service);
    }

    @Test
    void adminAndManagerCanListWithRoleAndActiveFiltersAndFetchById() {
        UUID id = UUID.randomUUID();
        AdminUserDetailResponse detail = sampleDetail(id, true, false);
        when(service.search(AdminRole.OPERATOR, true, 1, 10))
                .thenReturn(new AdminUserPageResponse(List.of(detail), 1, 10, 11, 2));
        when(service.get(id)).thenReturn(detail);

        assertThat(mockMvc.get().uri("/api/admin/users")
                .param("role", "OPERATOR")
                .param("active", "true")
                .param("page", "1")
                .param("size", "10")
                .with(signedIn(AdminRole.MANAGER)))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items[0].email").isEqualTo("ana@example.com");

        assertThat(mockMvc.get().uri("/api/admin/users/{id}", id).with(signedIn(AdminRole.ADMIN)))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.id").isEqualTo(id.toString());

        verify(service).search(AdminRole.OPERATOR, true, 1, 10);
        verify(service).get(id);
    }

    @Test
    void createRequiresCsrfAndValidatesFields() {
        assertThat(mockMvc.post().uri("/api/admin/users").with(signedIn(AdminRole.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Ana","email":"ana@example.com","password":"strong-password-123","role":"OPERATOR","modules":[]}
                        """))
                .hasStatus(403);

        assertThat(mockMvc.post().uri("/api/admin/users").with(signedIn(AdminRole.ADMIN)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"","email":"invalid","password":"short","role":"OPERATOR","modules":[]}
                        """))
                .hasStatus(400)
                .bodyJson().extractingPath("$.errors").isNotNull();

        assertThat(mockMvc.post().uri("/api/admin/users").with(signedIn(AdminRole.ADMIN)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Ana","email":"ana@example.com","password":"strong-password-123","role":"OPERATOR","modules":[null]}
                        """))
                .hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void createReturns201AndNormalizesRequest() {
        UUID id = UUID.randomUUID();
        when(service.create(any())).thenReturn(sampleDetail(id, true, false));

        assertThat(mockMvc.post().uri("/api/admin/users").with(signedIn(AdminRole.ADMIN)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":" Ana ","email":" ANA@Example.COM ","password":"strong-password-123","role":"OPERATOR","modules":["ORDERS"]}
                        """))
                .hasStatus(201)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.id").isEqualTo(id.toString());
                    assertThat(json).extractingPath("$.email").isEqualTo("ana@example.com");
                    assertThat(json).doesNotHavePath("$.password");
                    assertThat(json).doesNotHavePath("$.passwordHash");
                });

        verify(service).create(eq(new CreateAdminUserRequest(
                "Ana", "ana@example.com", "strong-password-123", AdminRole.OPERATOR, Set.of(AdminModule.ORDERS))));
    }

    @Test
    void updateActivateDeactivateAndResetTwoFactorEnforceCsrfAndDelegate() {
        UUID id = UUID.randomUUID();
        when(service.update(eq(id), any())).thenReturn(sampleDetail(id, true, true));
        when(service.deactivate(id)).thenReturn(sampleDetail(id, false, true));
        when(service.activate(id)).thenReturn(sampleDetail(id, true, true));
        when(service.resetTwoFactor(id)).thenReturn(sampleDetail(id, true, false));

        assertThat(mockMvc.put().uri("/api/admin/users/{id}", id).with(signedIn(AdminRole.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Ana","role":"OPERATOR","modules":["ORDERS"]}
                        """))
                .hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/deactivate", id).with(signedIn(AdminRole.ADMIN)))
                .hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/activate", id).with(signedIn(AdminRole.ADMIN)))
                .hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/2fa/reset", id).with(signedIn(AdminRole.ADMIN)))
                .hasStatus(403);

        assertThat(mockMvc.put().uri("/api/admin/users/{id}", id).with(signedIn(AdminRole.ADMIN)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":" Ana Editada ","role":"OPERATOR","modules":["ORDERS"]}
                        """))
                .hasStatusOk();
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/deactivate", id)
                .with(signedIn(AdminRole.ADMIN)).with(csrf()))
                .hasStatusOk()
                .bodyJson().extractingPath("$.active").isEqualTo(false);
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/activate", id)
                .with(signedIn(AdminRole.ADMIN)).with(csrf()))
                .hasStatusOk()
                .bodyJson().extractingPath("$.active").isEqualTo(true);
        assertThat(mockMvc.post().uri("/api/admin/users/{id}/2fa/reset", id)
                .with(signedIn(AdminRole.ADMIN)).with(csrf()))
                .hasStatusOk()
                .bodyJson().extractingPath("$.twoFactorEnabled").isEqualTo(false);

        verify(service).update(id, new UpdateAdminUserRequest("Ana Editada", AdminRole.OPERATOR,
                Set.of(AdminModule.ORDERS)));
        verify(service).deactivate(id);
        verify(service).activate(id);
        verify(service).resetTwoFactor(id);
    }

    @Test
    void rejectsInvalidPagingUuidRoleEnumAndUpdateBody() {
        UUID id = UUID.randomUUID();
        assertThat(mockMvc.get().uri("/api/admin/users").param("size", "0").with(signedIn(AdminRole.ADMIN)))
                .hasStatus(400);
        assertThat(mockMvc.get().uri("/api/admin/users").param("size", "101").with(signedIn(AdminRole.ADMIN)))
                .hasStatus(400);
        assertThat(mockMvc.get().uri("/api/admin/users").param("page", "-1").with(signedIn(AdminRole.ADMIN)))
                .hasStatus(400);
        assertThat(mockMvc.get().uri("/api/admin/users").param("role", "OWNER").with(signedIn(AdminRole.ADMIN)))
                .hasStatus(400);
        assertThat(mockMvc.get().uri("/api/admin/users/not-a-uuid").with(signedIn(AdminRole.ADMIN)))
                .hasStatus(400);
        assertThat(mockMvc.put().uri("/api/admin/users/{id}", id).with(signedIn(AdminRole.ADMIN)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"","role":null,"modules":[]}
                        """))
                .hasStatus(400)
                .bodyJson().extractingPath("$.errors").isNotNull();
        assertThat(mockMvc.put().uri("/api/admin/users/{id}", id).with(signedIn(AdminRole.ADMIN)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Ana","role":"UNKNOWN","modules":[]}
                        """))
                .hasStatus(400);
        verifyNoInteractions(service);
    }

    private static AdminUserDetailResponse sampleDetail(UUID id, boolean active, boolean twoFactorEnabled) {
        return new AdminUserDetailResponse(id, "Ana", "ana@example.com", AdminRole.OPERATOR,
                List.of(AdminModule.ORDERS), active, twoFactorEnabled, CREATED_AT);
    }

    private static RequestPostProcessor signedIn(AdminRole role) {
        return user("someone@example.com").authorities(new SimpleGrantedAuthority(role.authority()));
    }
}
