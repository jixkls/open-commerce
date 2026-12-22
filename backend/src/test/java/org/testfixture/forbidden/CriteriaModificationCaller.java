package io.github.jixkls.testfixture.forbidden;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaDelete;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.CriteriaUpdate;
import org.hibernate.Session;

/** Positive controls: criteria overloads and non-query methods with a String first parameter are allowed. */
public class CriteriaModificationCaller {

    void run(EntityManager entityManager, Session session, CriteriaUpdate<Object> update,
             CriteriaDelete<Object> delete, CriteriaQuery<Object> select) {
        entityManager.createQuery(update).executeUpdate();
        entityManager.createQuery(delete).executeUpdate();
        session.createSelectionQuery(select).getResultList();
        entityManager.createEntityGraph("graph");
    }
}
