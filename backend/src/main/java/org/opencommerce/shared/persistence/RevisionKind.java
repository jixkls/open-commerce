package org.opencommerce.shared.persistence;

import org.hibernate.envers.RevisionType;

public enum RevisionKind {
    CREATED,
    UPDATED,
    DELETED;

    static RevisionKind of(RevisionType revisionType) {
        return switch (revisionType) {
            case ADD -> CREATED;
            case MOD -> UPDATED;
            case DEL -> DELETED;
        };
    }
}
