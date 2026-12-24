package org.opencommerce.identity.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.Predicate;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.List;
import java.util.Locale;
import org.opencommerce.identity.dto.AuditLogSearch;
import org.opencommerce.identity.entity.AuditLogEntry;
import org.opencommerce.identity.entity.QAdminUser;
import org.opencommerce.identity.entity.QAuditLogEntry;
import org.springframework.stereotype.Repository;

@Repository
public class AuditLogQueries {

    private static final QAuditLogEntry ENTRY = QAuditLogEntry.auditLogEntry;
    private static final QAdminUser AUTHOR = new QAdminUser("author");

    private final JPAQueryFactory queryFactory;

    public AuditLogQueries(JPAQueryFactory queryFactory) {
        this.queryFactory = queryFactory;
    }

    public List<AuditLogEntry> search(AuditLogSearch search, long offset, int limit) {
        return queryFactory.selectFrom(ENTRY)
                .join(ENTRY.adminUser, AUTHOR).fetchJoin()
                .where(matching(search))
                .orderBy(ENTRY.occurredAt.desc(), ENTRY.id.desc())
                .offset(offset)
                .limit(limit)
                .fetch();
    }

    public long count(AuditLogSearch search) {
        Long total = queryFactory.select(ENTRY.count())
                .from(ENTRY)
                .join(ENTRY.adminUser, AUTHOR)
                .where(matching(search))
                .fetchOne();
        return total == null ? 0 : total;
    }

    private static Predicate matching(AuditLogSearch search) {
        BooleanBuilder where = new BooleanBuilder();
        if (hasText(search.author())) {
            String author = search.author().strip();
            where.and(AUTHOR.email.containsIgnoreCase(author).or(AUTHOR.name.containsIgnoreCase(author)));
        }
        if (hasText(search.entityType())) {
            where.and(ENTRY.entityType.equalsIgnoreCase(search.entityType().strip()));
        }
        if (search.entityId() != null) {
            where.and(ENTRY.entityId.eq(search.entityId()));
        }
        if (hasText(search.action())) {
            where.and(ENTRY.action.eq(search.action().strip().toUpperCase(Locale.ROOT)));
        }
        if (search.from() != null) {
            where.and(ENTRY.occurredAt.goe(search.from()));
        }
        if (search.to() != null) {
            where.and(ENTRY.occurredAt.lt(search.to()));
        }
        return where;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
