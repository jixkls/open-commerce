package io.github.jixkls.testfixture.forbidden;

import org.hibernate.Session;

/** Calls createQuery(String) through a subtype of EntityManager. */
public class SessionQueryCaller {

    Object run(Session session) {
        return session.createQuery("select 1", Integer.class).getSingleResult();
    }
}
