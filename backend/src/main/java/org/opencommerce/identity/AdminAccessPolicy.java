package org.opencommerce.identity;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Pure delegation and anti-escalation policy for admin roles and module assignments.
 */
public final class AdminAccessPolicy {

    private AdminAccessPolicy() {
    }

    public static boolean canManageRole(AdminRole actorRole, AdminRole targetRole) {
        return actorRole != null && actorRole.canManage(targetRole);
    }

    public static boolean canGrantModules(Set<AdminModule> actorEffectiveModules,
            Collection<AdminModule> requestedModules) {
        if (actorEffectiveModules == null || requestedModules == null) {
            return false;
        }
        for (AdminModule module : requestedModules) {
            if (module == null || !actorEffectiveModules.contains(module)) {
                return false;
            }
        }
        return true;
    }

    public static boolean canAssign(AdminRole actorRole, Set<AdminModule> actorEffectiveModules,
            AdminRole targetRole, Collection<AdminModule> requestedModules) {
        if (!canManageRole(actorRole, targetRole)) {
            return false;
        }
        if (targetRole.hasAllModules()) {
            return requestedModules == null || requestedModules.isEmpty();
        }
        return canGrantModules(actorEffectiveModules, requestedModules);
    }

    public static Set<AdminModule> resolveStoredModules(AdminRole targetRole,
            Collection<AdminModule> requestedModules) {
        Objects.requireNonNull(targetRole, "targetRole must not be null");
        if (targetRole.hasAllModules() || requestedModules == null || requestedModules.isEmpty()) {
            return Set.of();
        }
        EnumSet<AdminModule> modules = EnumSet.noneOf(AdminModule.class);
        for (AdminModule module : requestedModules) {
            if (module == null) {
                throw new IllegalArgumentException("Admin module must not be null");
            }
            modules.add(module);
        }
        return Collections.unmodifiableSet(modules);
    }
}
