package org.opencommerce.shared.persistence;

import org.hibernate.exception.ConstraintViolationException;

public final class ConstraintViolationHelper {

    private ConstraintViolationHelper() {
    }

    public static boolean hasConstraintViolation(Throwable ex, String constraintName) {
        for (Throwable current = ex; current != null; current = current.getCause()) {
            if (current instanceof ConstraintViolationException violation
                    && constraintName.equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
