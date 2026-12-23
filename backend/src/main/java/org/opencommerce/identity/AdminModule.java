package org.opencommerce.identity;

/**
 * Assignable admin panel modules used to grant scoped access to {@code MANAGER} and {@code OPERATOR} accounts.
 * {@code OWNER} and {@code ADMIN} implicitly hold every module.
 */
public enum AdminModule {
    CATALOG,
    ORDERS,
    CUSTOMERS,
    COUPONS,
    CONTENT,
    EMAILS,
    AUDIT,
    INTEGRATIONS,
    MERCADO_LIVRE;

    public static final String AUTHORITY_PREFIX = "MODULE_";

    public String authority() {
        return AUTHORITY_PREFIX + name();
    }
}
