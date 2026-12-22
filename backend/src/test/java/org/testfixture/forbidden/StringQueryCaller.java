package io.github.jixkls.testfixture.forbidden;

import jakarta.persistence.EntityManager;

public class StringQueryCaller {

    Object run(EntityManager entityManager) {
        return entityManager.createQuery("select 1", Integer.class).getSingleResult();
    }
}
