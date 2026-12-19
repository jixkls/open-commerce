package io.github.jixkls.testfixture.forbidden;

import jakarta.persistence.EntityManager;

public class NativeQueryCaller {

    Object run(EntityManager entityManager) {
        return entityManager.createNativeQuery("select 1").getSingleResult();
    }
}
