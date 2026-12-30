package org.opencommerce.shared.persistence;

import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class EntityHistoryReader {

    private final EntityManager entityManager;

    public EntityHistoryReader(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    // snapshot must tolerate null values (e.g. LinkedHashMap, not Map.of) and never expose secrets.
    @Transactional(readOnly = true)
    public <T> List<EntityRevision> read(Class<T> entityClass, Object id,
            Function<? super T, ? extends Map<String, ?>> snapshot) {
        List<?> rows = AuditReaderFactory.get(entityManager).createQuery()
                .forRevisionsOfEntity(entityClass, false, true)
                .add(AuditEntity.id().eq(id))
                .addOrder(AuditEntity.revisionNumber().asc())
                .getResultList();

        List<EntityRevision> revisions = new ArrayList<>(rows.size());
        Map<String, ?> previous = Map.of();
        for (Object row : rows) {
            Object[] columns = (Object[]) row;
            AuditRevision revision = (AuditRevision) columns[1];
            RevisionType revisionType = (RevisionType) columns[2];
            Map<String, ?> current = revisionType == RevisionType.DEL
                    ? Map.of()
                    : snapshot.apply(entityClass.cast(columns[0]));
            revisions.add(new EntityRevision(revision.getId(), revision.getRevisionTimestamp(),
                    revision.getChangedBy(), RevisionKind.of(revisionType), FieldChange.between(previous, current)));
            previous = current;
        }
        return revisions.reversed();
    }
}
