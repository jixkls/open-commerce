package org.opencommerce.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.error.ConflictException;
import org.opencommerce.shared.error.NotFoundException;
import org.opencommerce.shared.error.TooManyAttemptsException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(GlobalExceptionHandlerTest.SampleErrorController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, GlobalExceptionHandlerTest.SampleErrorController.class})
class GlobalExceptionHandlerTest {

    @Autowired
    MockMvcTester mockMvc;

    @RestController
    static class SampleErrorController {

        @GetMapping("/test/business")
        void business() {
            throw new BusinessException("sample-error", "Insufficient stock");
        }

        @GetMapping("/test/business-with-properties")
        void businessWithProperties() {
            throw new BusinessException(
                    "product-activation-requirements",
                    "Missing requirements",
                    Map.of("missingRequirements", List.of("MISSING_IMAGE")));
        }

        @GetMapping("/test/not-found")
        void notFound() {
            throw new NotFoundException("item-not-found", "Item not found");
        }

        @GetMapping("/test/conflict")
        void conflict() {
            throw new ConflictException("concurrent-modification", "Already modified");
        }

        @GetMapping("/test/optimistic-lock")
        void optimisticLock() {
            throw new ObjectOptimisticLockingFailureException("AdminUser", "secret-internal-id");
        }

        @PostMapping("/test/validate")
        void validate(@Valid @RequestBody SampleRequest request) {
        }

        @GetMapping("/test/access-denied")
        void accessDenied() {
            throw new AccessDeniedException("internal reason");
        }

        @GetMapping("/test/bad-credentials")
        void badCredentials() {
            throw new BadCredentialsException("internal reason");
        }

        @GetMapping("/test/authentication")
        void authentication() {
            throw new InsufficientAuthenticationException("internal reason");
        }

        @GetMapping("/test/too-many-attempts/{retryAfterMillis}")
        void tooManyAttempts(@PathVariable long retryAfterMillis) {
            throw new TooManyAttemptsException(Duration.ofMillis(retryAfterMillis));
        }

        @GetMapping("/test/unexpected")
        void unexpected() {
            throw new IllegalStateException("Sensitive database password leaked");
        }
    }

    record SampleRequest(@NotBlank String name) {
    }

    @Test
    void businessErrorReturns422ProblemDetail() {
        assertThat(mockMvc.get().uri("/test/business"))
                .hasStatus(422)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.status").isEqualTo(422);
                    assertThat(json).extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/sample-error");
                    assertThat(json).extractingPath("$.detail").isEqualTo("Insufficient stock");
                });
    }

    @Test
    void businessErrorWithPropertiesIncludesExtensionFieldsInProblemDetail() {
        assertThat(mockMvc.get().uri("/test/business-with-properties"))
                .hasStatus(422)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.type")
                            .isEqualTo("https://open-commerce.dev/problems/product-activation-requirements");
                    assertThat(json).extractingPath("$.missingRequirements[0]").isEqualTo("MISSING_IMAGE");
                });
    }

    @Test
    void notFoundReturns404() {
        assertThat(mockMvc.get().uri("/test/not-found"))
                .hasStatus(404)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.status").isEqualTo(404);
                    assertThat(json).extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/item-not-found");
                });
    }

    @Test
    void conflictAndOptimisticLockReturn409WithoutInternalDetails() {
        assertProblem("/test/conflict", 409, "concurrent-modification", "Already modified");

        assertThat(mockMvc.get().uri("/test/optimistic-lock"))
                .hasStatus(409)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.status").isEqualTo(409);
                    assertThat(json).extractingPath("$.type")
                            .isEqualTo("https://open-commerce.dev/problems/concurrent-modification");
                    assertThat(json).extractingPath("$.detail").asString()
                            .doesNotContain("secret-internal-id")
                            .doesNotContain("AdminUser");
                });
    }

    @Test
    void validationErrorReturns400WithFieldErrors() {
        assertThat(mockMvc.post().uri("/test/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\"}"))
                .hasStatus(400)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/validation-error");
                    assertThat(json).extractingPath("$.errors[0].field").isEqualTo("name");
                });
    }

    @Test
    void malformedJsonBodyReturns400ProblemDetail() {
        assertThat(mockMvc.post().uri("/test/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":"))
                .hasStatus(400)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .satisfies(json -> assertThat(json).extractingPath("$.status").isEqualTo(400));
    }

    @Test
    void unknownRouteReturns404ProblemDetail() {
        assertThat(mockMvc.get().uri("/test/does-not-exist"))
                .hasStatus(404)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .satisfies(json -> assertThat(json).extractingPath("$.status").isEqualTo(404));
    }

    @Test
    void wrongHttpMethodReturns405ProblemDetail() {
        assertThat(mockMvc.post().uri("/test/business"))
                .hasStatus(405)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .satisfies(json -> assertThat(json).extractingPath("$.status").isEqualTo(405));
    }

    @Test
    void unexpectedErrorHidesDetails() {
        assertThat(mockMvc.get().uri("/test/unexpected"))
                .hasStatus(500)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.status").isEqualTo(500);
                    assertThat(json).extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/internal-error");
                    assertThat(json).extractingPath("$.detail").asString()
                            .doesNotContain("Sensitive database password")
                            .doesNotContain("at org.opencommerce");
                });
    }

    @Test
    void accessDeniedReturns403ProblemDetail() {
        assertProblem("/test/access-denied", 403, "forbidden", "Access denied");
    }

    @Test
    void badCredentialsReturns401InvalidCredentials() {
        assertProblem("/test/bad-credentials", 401, "invalid-credentials", "Invalid email or password");
    }

    @Test
    void otherAuthenticationErrorReturns401Unauthorized() {
        assertProblem("/test/authentication", 401, "unauthorized", "Authentication is required");
    }

    @Test
    void tooManyAttemptsReturns429ProblemDetail() {
        assertProblem("/test/too-many-attempts/60000", 429, "too-many-attempts",
                "Too many attempts. Try again later.");
        assertThat(mockMvc.get().uri("/test/too-many-attempts/60000"))
                .bodyJson().extractingPath("$.title").isEqualTo("Too many attempts");
    }

    @Test
    void retryAfterIsInWholeSecondsRoundedUpAndAtLeastOne() {
        assertRetryAfter(60_000, "60");
        assertRetryAfter(59_001, "60");
        assertRetryAfter(1, "1");
        assertRetryAfter(0, "1");
    }

    private void assertRetryAfter(long retryAfterMillis, String expectedSeconds) {
        assertThat(mockMvc.get().uri("/test/too-many-attempts/" + retryAfterMillis))
                .hasStatus(429)
                .hasHeader(HttpHeaders.RETRY_AFTER, expectedSeconds);
    }

    private void assertProblem(String uri, int status, String type, String detail) {
        assertThat(mockMvc.get().uri(uri))
                .hasStatus(status)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.type").isEqualTo("https://open-commerce.dev/problems/" + type);
                    assertThat(json).extractingPath("$.detail").isEqualTo(detail);
                });
    }
}
