package org.opencommerce.identity;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Administrative role hierarchy ordered from highest to lowest privilege:
 * {@code ADMIN > MANAGER > OPERATOR}.
 */
public enum AdminRole {
    ADMIN(3),
    MANAGER(2),
    OPERATOR(1);

    public static final String AUTHORITY_PREFIX = "ROLE_";

    private final int level;

    AdminRole(int level) {
        this.level = level;
    }

    public int level() {
        return level;
    }

    public String authority() {
        return AUTHORITY_PREFIX + name();
    }

    public boolean hasAllModules() {
        return this == ADMIN;
    }

    public boolean canManageUsers() {
        return this != OPERATOR;
    }

    public boolean canManage(AdminRole targetRole) {
        if (targetRole == null) {
            return false;
        }
        return this == ADMIN || this.level > targetRole.level;
    }

    public Set<AdminRole> manageableRoles() {
        EnumSet<AdminRole> roles = EnumSet.noneOf(AdminRole.class);
        for (AdminRole candidate : values()) {
            if (canManage(candidate)) {
                roles.add(candidate);
            }
        }
        return Collections.unmodifiableSet(roles);
    }
}
