package org.opencommerce.identity.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.opencommerce.identity.AdminAccessPolicy;
import org.opencommerce.identity.AdminModule;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.shared.persistence.BaseEntity;

@Entity
@Table(name = "admin_user")
public class AdminUser extends BaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "email", nullable = false, length = 100)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private AdminRole role;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "admin_user_module", joinColumns = @JoinColumn(name = "admin_user_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "module", nullable = false, length = 40)
    private Set<AdminModule> grantedModules = new HashSet<>();

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "totp_secret_enc", length = 512)
    private String totpSecretEnc;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recovery_codes")
    private String recoveryCodesJson;

    @Column(name = "totp_last_used_step")
    private Long totpLastUsedStep;

    protected AdminUser() {
    }

    public AdminUser(String name, String email, String passwordHash, AdminRole role) {
        this(name, email, passwordHash, role, Set.of());
    }

    public AdminUser(String name, String email, String passwordHash, AdminRole role,
            Collection<AdminModule> grantedModules) {
        this.name = name;
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.role = role;
        this.active = true;
        replaceGrantedModules(grantedModules);
    }

    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public void replaceGrantedModules(Collection<AdminModule> modules) {
        Set<AdminModule> desired = AdminAccessPolicy.resolveStoredModules(this.role, modules);
        if (this.grantedModules.equals(desired)) {
            return;
        }
        this.grantedModules.retainAll(desired);
        this.grantedModules.addAll(desired);
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public AdminRole getRole() {
        return role;
    }

    public Set<AdminModule> getGrantedModules() {
        return Set.copyOf(grantedModules);
    }

    public Set<AdminModule> effectiveModules() {
        if (role.hasAllModules()) {
            return Collections.unmodifiableSet(EnumSet.allOf(AdminModule.class));
        }
        return Set.copyOf(grantedModules);
    }

    public List<AdminModule> effectiveModulesSorted() {
        return effectiveModules().stream().sorted().toList();
    }

    public boolean isActive() {
        return active;
    }

    public boolean isTwoFactorEnabled() {
        return totpSecretEnc != null && !totpSecretEnc.isBlank();
    }

    public String getTotpSecretEnc() {
        return totpSecretEnc;
    }

    public String getRecoveryCodesJson() {
        return recoveryCodesJson;
    }

    public Long getTotpLastUsedStep() {
        return totpLastUsedStep;
    }

    public void rename(String name) {
        this.name = name;
    }

    public void changeAccess(AdminRole role, Collection<AdminModule> grantedModules) {
        this.role = Objects.requireNonNull(role, "role must not be null");
        replaceGrantedModules(grantedModules);
    }

    public void deactivate() {
        this.active = false;
    }

    public void activate() {
        this.active = true;
    }

    public void resetTwoFactor() {
        this.totpSecretEnc = null;
        this.recoveryCodesJson = null;
        this.totpLastUsedStep = null;
    }

    public void enableTwoFactor(String totpSecretEnc, String recoveryCodesJson, long initialUsedStep) {
        this.totpSecretEnc = totpSecretEnc;
        this.recoveryCodesJson = recoveryCodesJson;
        this.totpLastUsedStep = initialUsedStep;
    }

    public void recordTotpStep(long step) {
        this.totpLastUsedStep = step;
    }

    public void updateRecoveryCodesJson(String recoveryCodesJson) {
        this.recoveryCodesJson = recoveryCodesJson;
    }
}
