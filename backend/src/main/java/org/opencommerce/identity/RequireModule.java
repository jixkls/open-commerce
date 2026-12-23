package org.opencommerce.identity;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Restricts an admin endpoint to authenticated users holding the given {@link AdminModule} authority.
 * {@code OWNER} and {@code ADMIN} hold every module implicitly; {@code MANAGER} and {@code OPERATOR}
 * must have the module granted in {@code admin_user_module}.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAuthority('MODULE_{value}')")
public @interface RequireModule {

    AdminModule value();
}
