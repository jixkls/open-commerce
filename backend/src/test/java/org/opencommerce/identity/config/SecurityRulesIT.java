package org.opencommerce.identity.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminOnly;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.CanManageUsers;
import org.opencommerce.identity.RequireModule;
import org.opencommerce.identity.RequireRole;
import org.opencommerce.identity.TwoFactorAuthority;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.opencommerce.identity.service.AdminUserDetailsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, SecurityRulesIT.TestSecuredController.class})
class SecurityRulesIT {

    private static final String PROBLEM_PREFIX = "https://open-commerce.dev/problems/";

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    AdminUserRepository adminUserRepository;

    @Autowired
    AdminUserDetailsService adminUserDetailsService;

    @BeforeEach
    @AfterEach
    void cleanAdminUsers() {
        adminUserRepository.deleteAll();
    }

    @RestController
    static class TestSecuredController {

        @GetMapping("/api/admin/test/any")
        String getAny() {
            return "ok";
        }

        @PostMapping("/api/admin/test/any")
        String postAny() {
            return "ok";
        }

        @AdminOnly
        @GetMapping("/api/admin/test/admin-only")
        String adminOnly() {
            return "ok";
        }

        @CanManageUsers
        @GetMapping("/api/admin/test/users")
        String users() {
            return "ok";
        }

        @RequireRole(AdminRole.OPERATOR)
        @GetMapping("/api/admin/test/operator-role")
        String operatorRole() {
            return "ok";
        }

        @RequireModule(AdminModule.COUPONS)
        @GetMapping("/api/admin/test/coupons")
        String coupons() {
            return "ok";
        }

        @PostMapping("/api/webhooks/test")
        String webhook() {
            return "ok";
        }
    }

    @Test
    void publicRoutesAreOpen() {
        assertThat(mockMvc.get().uri("/api/store/meta")).hasStatusOk();
        assertThat(mockMvc.get().uri("/actuator/health")).hasStatusOk();
        assertThat(mockMvc.get().uri("/v3/api-docs")).hasStatusOk();
    }

    @Test
    void adminRouteWithoutSessionReturns401ProblemDetail() {
        assertThat(mockMvc.get().uri("/api/admin/test/any"))
                .hasStatus(401)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").asString().endsWith("/unauthorized");
    }

    @Test
    void unknownRouteIsDenied() {
        // denyAll on an anonymous request is handled by the authentication entry point, hence 401 and not 403.
        assertThat(mockMvc.get().uri("/internal/anything")).hasStatus(401);
    }

    @Test
    void managerAndOperatorReachUnrestrictedAdminRoute() {
        assertThat(mockMvc.get().uri("/api/admin/test/any").with(user("m@example.com").roles("MANAGER")))
                .hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/any").with(user("op@example.com").roles("OPERATOR")))
                .hasStatusOk();
    }

    @Test
    void managerAndOperatorAreForbiddenFromAdminOnlyRoute() {
        assertThat(mockMvc.get().uri("/api/admin/test/admin-only").with(user("m@example.com").roles("MANAGER")))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
        assertThat(mockMvc.get().uri("/api/admin/test/admin-only").with(user("op@example.com").roles("OPERATOR")))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
    }

    @Test
    void adminReachesAdminOnlyRoute() {
        assertThat(mockMvc.get().uri("/api/admin/test/admin-only").with(user("a@example.com").roles("ADMIN")))
                .hasStatusOk();
    }

    @Test
    void canManageUsersAllowsAdminAndManagerAndDeniesOperator() {
        assertThat(mockMvc.get().uri("/api/admin/test/users").with(user("a@example.com").roles("ADMIN")))
                .hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/users").with(user("m@example.com").roles("MANAGER")))
                .hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/users").with(user("op@example.com").roles("OPERATOR")))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
    }

    @Test
    void requireModuleChecksGrantedModuleAuthority() {
        assertThat(mockMvc.get().uri("/api/admin/test/coupons")
                .with(user("m@example.com").authorities(
                        new SimpleGrantedAuthority(AdminRole.MANAGER.authority()),
                        new SimpleGrantedAuthority(AdminModule.COUPONS.authority()))))
                .hasStatusOk();

        assertThat(mockMvc.get().uri("/api/admin/test/coupons")
                .with(user("m@example.com").authorities(
                        new SimpleGrantedAuthority(AdminRole.MANAGER.authority()),
                        new SimpleGrantedAuthority(AdminModule.CATALOG.authority()))))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
    }

    @Test
    void roleHierarchyGrantsExpectedAccessForLoadedUsers() {
        adminUserRepository.saveAndFlush(new AdminUser("Admin", "admin-rh@example.com", "hash", AdminRole.ADMIN));
        adminUserRepository.saveAndFlush(new AdminUser("Manager", "manager-rh@example.com", "hash", AdminRole.MANAGER));
        adminUserRepository.saveAndFlush(new AdminUser("Operator", "operator-rh@example.com", "hash", AdminRole.OPERATOR));

        UserDetails admin = adminUserDetailsService.loadUserByUsername("admin-rh@example.com");
        UserDetails manager = adminUserDetailsService.loadUserByUsername("manager-rh@example.com");
        UserDetails operator = adminUserDetailsService.loadUserByUsername("operator-rh@example.com");

        assertThat(mockMvc.get().uri("/api/admin/test/any").with(user(admin))).hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/any").with(user(manager))).hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/any").with(user(operator))).hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/any").with(user("c@example.com").roles("CUSTOMER")))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");

        assertThat(mockMvc.get().uri("/api/admin/test/operator-role").with(user(admin))).hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/operator-role").with(user(manager))).hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/operator-role").with(user(operator))).hasStatusOk();

        assertThat(mockMvc.get().uri("/api/admin/test/users").with(user(admin))).hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/users").with(user(manager))).hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/users").with(user(operator)))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");

        assertThat(mockMvc.get().uri("/api/admin/test/admin-only").with(user(admin))).hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/admin-only").with(user(manager)))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
        assertThat(mockMvc.get().uri("/api/admin/test/admin-only").with(user(operator)))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
    }

    @Test
    void adminWriteWithoutCsrfIsForbidden() {
        assertThat(mockMvc.post().uri("/api/admin/test/any").with(user("a@example.com").roles("ADMIN")))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
    }

    @Test
    void adminWriteWithCsrfSucceeds() {
        assertThat(mockMvc.post().uri("/api/admin/test/any").with(user("a@example.com").roles("ADMIN")).with(csrf()))
                .hasStatusOk();
    }

    @Test
    void preTwoFactorAuthoritiesCannotAccessAdminEndpoints() {
        var enrollment = user("pending@example.com")
                .authorities(new SimpleGrantedAuthority(TwoFactorAuthority.ENROLLMENT));
        var verification = user("pending@example.com")
                .authorities(new SimpleGrantedAuthority(TwoFactorAuthority.VERIFICATION));

        assertThat(mockMvc.get().uri("/api/admin/test/any").with(enrollment))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
        assertThat(mockMvc.get().uri("/api/admin/test/any").with(verification))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
        assertThat(mockMvc.post().uri("/api/admin/auth/2fa/verify").with(enrollment).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"123456\"}"))
                .hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/auth/2fa/setup").with(verification).with(csrf()))
                .hasStatus(403);

        var fullAdmin = user("a@example.com").roles("ADMIN");
        assertThat(mockMvc.post().uri("/api/admin/auth/2fa/setup").with(fullAdmin).with(csrf()))
                .hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/auth/2fa/enroll").with(fullAdmin).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"123456\"}"))
                .hasStatus(403);
        assertThat(mockMvc.post().uri("/api/admin/auth/2fa/verify").with(fullAdmin).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"123456\"}"))
                .hasStatus(403);
    }

    @Test
    void webhookAcceptsPostWithoutCsrf() {
        assertThat(mockMvc.post().uri("/api/webhooks/test")).hasStatusOk();
    }
}
