package org.opencommerce.identity.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.CanManageUsers;
import org.opencommerce.identity.OwnerOrAdmin;
import org.opencommerce.identity.RequireModule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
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

        @OwnerOrAdmin
        @GetMapping("/api/admin/test/managers")
        String managers() {
            return "ok";
        }

        @CanManageUsers
        @GetMapping("/api/admin/test/users")
        String users() {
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
    void managerAndOperatorAreForbiddenFromOwnerOrAdminRoute() {
        assertThat(mockMvc.get().uri("/api/admin/test/managers").with(user("m@example.com").roles("MANAGER")))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
        assertThat(mockMvc.get().uri("/api/admin/test/managers").with(user("op@example.com").roles("OPERATOR")))
                .hasStatus(403)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.type").isEqualTo(PROBLEM_PREFIX + "forbidden");
    }

    @Test
    void adminAndOwnerReachOwnerOrAdminRoute() {
        assertThat(mockMvc.get().uri("/api/admin/test/managers").with(user("a@example.com").roles("ADMIN")))
                .hasStatusOk();
        assertThat(mockMvc.get().uri("/api/admin/test/managers").with(user("o@example.com").roles("OWNER")))
                .hasStatusOk();
    }

    @Test
    void canManageUsersAllowsOwnerAdminManagerAndDeniesOperator() {
        assertThat(mockMvc.get().uri("/api/admin/test/users").with(user("o@example.com").roles("OWNER")))
                .hasStatusOk();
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
                        new SimpleGrantedAuthority("ROLE_MANAGER"),
                        new SimpleGrantedAuthority(AdminModule.COUPONS.authority()))))
                .hasStatusOk();

        assertThat(mockMvc.get().uri("/api/admin/test/coupons")
                .with(user("m@example.com").authorities(
                        new SimpleGrantedAuthority("ROLE_MANAGER"),
                        new SimpleGrantedAuthority(AdminModule.CATALOG.authority()))))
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
    void webhookAcceptsPostWithoutCsrf() {
        assertThat(mockMvc.post().uri("/api/webhooks/test")).hasStatusOk();
    }
}
