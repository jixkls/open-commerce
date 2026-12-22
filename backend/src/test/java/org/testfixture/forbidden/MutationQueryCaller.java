package io.github.jixkls.testfixture.forbidden;

import org.hibernate.Session;

public class MutationQueryCaller {

    int run(Session session) {
        return session.createMutationQuery("delete from Object").executeUpdate();
    }
}
