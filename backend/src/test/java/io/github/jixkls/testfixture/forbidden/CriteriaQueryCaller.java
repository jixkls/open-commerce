package io.github.jixkls.testfixture.forbidden;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaQuery;

/** Positive control: createQuery(CriteriaQuery) is allowed. */
public class CriteriaQueryCaller {

    Object run(EntityManager entityManager) {
        CriteriaQuery<Integer> criteriaQuery = entityManager.getCriteriaBuilder().createQuery(Integer.class);
        return entityManager.createQuery(criteriaQuery).getSingleResult();
    }
}
