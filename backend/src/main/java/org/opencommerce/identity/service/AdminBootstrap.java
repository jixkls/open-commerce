package org.opencommerce.identity.service;

import jakarta.validation.Validator;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.config.AdminBootstrapProperties;
import org.opencommerce.identity.dto.AdminLoginRequest;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.repository.AdminUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AdminBootstrap implements ApplicationRunner {

    static final int MIN_PASSWORD_LENGTH = 12;
    static final int MAX_PASSWORD_LENGTH = 200;
    static final int MAX_NAME_LENGTH = 100;

    private static final Logger LOGGER = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final AdminBootstrapProperties adminBootstrapProperties;
    private final Validator validator;

    public AdminBootstrap(AdminUserRepository adminUserRepository, PasswordEncoder passwordEncoder,
            AdminBootstrapProperties adminBootstrapProperties, Validator validator) {
        this.adminUserRepository = adminUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.adminBootstrapProperties = adminBootstrapProperties;
        this.validator = validator;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        if (adminUserRepository.existsByRole(AdminRole.ADMIN)) {
            LOGGER.info("Initial admin already exists; bootstrap configuration ignored");
            return;
        }
        if (isBlank(adminBootstrapProperties.email()) || isBlank(adminBootstrapProperties.name())
                || isBlank(adminBootstrapProperties.password())) {
            LOGGER.warn("No admin user exists. Set OPENCOMMERCE_ADMIN_BOOTSTRAP_EMAIL, "
                    + "OPENCOMMERCE_ADMIN_BOOTSTRAP_NAME and OPENCOMMERCE_ADMIN_BOOTSTRAP_PASSWORD to create one.");
            return;
        }
        if (adminBootstrapProperties.password().length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "OPENCOMMERCE_ADMIN_BOOTSTRAP_PASSWORD must have at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        if (!validator.validateValue(AdminLoginRequest.class, "email",
                AdminUser.normalizeEmail(adminBootstrapProperties.email())).isEmpty()) {
            throw new IllegalStateException("OPENCOMMERCE_ADMIN_BOOTSTRAP_EMAIL must be a valid e-mail address "
                    + "with at most 100 characters");
        }
        requireAtMost("OPENCOMMERCE_ADMIN_BOOTSTRAP_NAME", adminBootstrapProperties.name(), MAX_NAME_LENGTH);
        requireAtMost("OPENCOMMERCE_ADMIN_BOOTSTRAP_PASSWORD", adminBootstrapProperties.password(),
                MAX_PASSWORD_LENGTH);
        adminUserRepository.save(new AdminUser(adminBootstrapProperties.name(), adminBootstrapProperties.email(),
                passwordEncoder.encode(adminBootstrapProperties.password()), AdminRole.ADMIN));
        LOGGER.info("Initial admin created from bootstrap configuration");
    }

    private static void requireAtMost(String variableName, String value, int maximumLength) {
        if (value.length() > maximumLength) {
            throw new IllegalStateException(variableName + " must have at most " + maximumLength + " characters");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
