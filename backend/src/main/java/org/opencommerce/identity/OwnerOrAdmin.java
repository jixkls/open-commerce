package org.opencommerce.identity;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Restricts an admin endpoint strictly to the {@code OWNER} and {@code ADMIN} roles;
 * {@code MANAGER} and {@code OPERATOR} are denied. Prefer {@link RequireModule} for domain module
 * access and {@link CanManageUsers} for hierarchical user management.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
public @interface OwnerOrAdmin {
}
