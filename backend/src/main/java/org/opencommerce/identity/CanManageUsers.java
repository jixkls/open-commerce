package org.opencommerce.identity;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Restricts an admin user-management endpoint to {@code ADMIN} and {@code MANAGER}.
 * Target-role hierarchy and anti-escalation rules are enforced via {@link AdminAccessPolicy}.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@RequireRole(AdminRole.MANAGER)
public @interface CanManageUsers {
}
