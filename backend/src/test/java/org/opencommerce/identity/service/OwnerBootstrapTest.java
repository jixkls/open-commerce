package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.config.AdminBootstrapProperties;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class OwnerBootstrapTest {

    private static final String VALID_PASSWORD = "twelve-chars!";

    @Mock
    AdminUserRepository adminUserRepository;

    @Mock
    PasswordEncoder passwordEncoder;

    @Mock
    ApplicationArguments applicationArguments;

    private OwnerBootstrap ownerBootstrap(String email, String name, String password) {
        return new OwnerBootstrap(adminUserRepository, passwordEncoder,
                new AdminBootstrapProperties(email, name, password));
    }

    @Test
    void createsOwnerWhenNoneExists() {
        when(adminUserRepository.existsByRole(AdminRole.OWNER)).thenReturn(false);
        when(passwordEncoder.encode(VALID_PASSWORD)).thenReturn("encoded-hash");

        ownerBootstrap("  Owner@Example.com ", "Owner", VALID_PASSWORD).run(applicationArguments);

        ArgumentCaptor<AdminUser> savedAdminUser = ArgumentCaptor.forClass(AdminUser.class);
        verify(adminUserRepository).save(savedAdminUser.capture());
        assertThat(savedAdminUser.getValue().getRole()).isEqualTo(AdminRole.OWNER);
        assertThat(savedAdminUser.getValue().getEmail()).isEqualTo("owner@example.com");
        assertThat(savedAdminUser.getValue().getName()).isEqualTo("Owner");
        assertThat(savedAdminUser.getValue().getPasswordHash()).isEqualTo("encoded-hash");
    }

    @Test
    void ignoresConfigurationWhenOwnerExists() {
        when(adminUserRepository.existsByRole(AdminRole.OWNER)).thenReturn(true);

        ownerBootstrap("owner@example.com", "Owner", VALID_PASSWORD).run(applicationArguments);

        verify(adminUserRepository).existsByRole(AdminRole.OWNER);
        verifyNoMoreInteractions(adminUserRepository);
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void skipsWhenConfigurationIsIncomplete() {
        when(adminUserRepository.existsByRole(AdminRole.OWNER)).thenReturn(false);

        assertThatCode(() -> ownerBootstrap("", "Owner", VALID_PASSWORD).run(applicationArguments))
                .doesNotThrowAnyException();
        assertThatCode(() -> ownerBootstrap("owner@example.com", "  ", VALID_PASSWORD).run(applicationArguments))
                .doesNotThrowAnyException();
        assertThatCode(() -> ownerBootstrap("owner@example.com", "Owner", "").run(applicationArguments))
                .doesNotThrowAnyException();

        verify(adminUserRepository, never()).save(any());
    }

    @Test
    void rejectsShortPasswordOnlyWhenOwnerWouldBeCreated() {
        String elevenCharacters = "x".repeat(OwnerBootstrap.MIN_PASSWORD_LENGTH - 1);
        when(adminUserRepository.existsByRole(AdminRole.OWNER)).thenReturn(false, true);

        assertThatThrownBy(() -> ownerBootstrap("owner@example.com", "Owner", elevenCharacters)
                .run(applicationArguments))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("OPENCOMMERCE_ADMIN_BOOTSTRAP_PASSWORD must have at least 12 characters");
        assertThatCode(() -> ownerBootstrap("owner@example.com", "Owner", elevenCharacters)
                .run(applicationArguments))
                .doesNotThrowAnyException();

        verify(adminUserRepository, never()).save(any());
    }

    @ParameterizedTest
    @MethodSource("oversizedConfigurations")
    void rejectsOversizedFieldsNamingTheVariable(String email, String name, String password, String expectedMessage) {
        when(adminUserRepository.existsByRole(AdminRole.OWNER)).thenReturn(false);

        assertThatThrownBy(() -> ownerBootstrap(email, name, password).run(applicationArguments))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(expectedMessage);

        verify(adminUserRepository, never()).save(any());
    }

    static Stream<Arguments> oversizedConfigurations() {
        String tooLongEmail = "x".repeat(OwnerBootstrap.MAX_EMAIL_LENGTH - "@example.com".length() + 1) + "@example.com";
        return Stream.of(
                Arguments.of(tooLongEmail, "Owner", VALID_PASSWORD,
                        "OPENCOMMERCE_ADMIN_BOOTSTRAP_EMAIL must have at most 100 characters"),
                Arguments.of("owner@example.com", "n".repeat(OwnerBootstrap.MAX_NAME_LENGTH + 1), VALID_PASSWORD,
                        "OPENCOMMERCE_ADMIN_BOOTSTRAP_NAME must have at most 100 characters"),
                Arguments.of("owner@example.com", "Owner", "p".repeat(OwnerBootstrap.MAX_PASSWORD_LENGTH + 1),
                        "OPENCOMMERCE_ADMIN_BOOTSTRAP_PASSWORD must have at most 200 characters"));
    }
}
