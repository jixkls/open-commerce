package org.opencommerce.identity;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Restricts an admin endpoint to the OWNER and ADMIN roles (rows 4 to 6 of the permission matrix);
 * OPERATOR is denied. Endpoints without this annotation are open to every authenticated admin role.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
public @interface OwnerOrAdmin {
}
