package org.testfixture.forbidden;

import org.hibernate.Session;

public class SelectionQueryCaller {

    Object run(Session session) {
        return session.createSelectionQuery("from Object", Object.class).getSingleResult();
    }
}
