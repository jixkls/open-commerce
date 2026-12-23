package org.opencommerce.identity;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Administrative role hierarchy ordered from highest to lowest privilege:
 * {@code OWNER > ADMIN > MANAGER > OPERATOR}.
 */
public enum AdminRole {
    OWNER(4),
    ADMIN(3),
    MANAGER(2),
    OPERATOR(1);

    private final int level;

    AdminRole(int level) {
        this.level = level;
    }

    public int level() {
        return level;
    }

    public boolean hasAllModules() {
        return this == OWNER || this == ADMIN;
    }

    public boolean canManageUsers() {
        return this != OPERATOR;
    }

    public boolean canManage(AdminRole targetRole) {
        if (targetRole == null) {
            return false;
        }
        return this == OWNER || this.level > targetRole.level;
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
