package org.opencommerce.notification.repository;

import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.List;
import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.entity.EmailLog;
import org.opencommerce.notification.entity.QEmailLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class EmailLogRepositoryImpl implements EmailLogRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    EmailLogRepositoryImpl(JPAQueryFactory queryFactory) {
        this.queryFactory = queryFactory;
    }

    @Override
    public Page<EmailLog> search(EmailStatus status, String recipientContains, Pageable pageable) {
        QEmailLog emailLog = QEmailLog.emailLog;
        BooleanExpression statusFilter = status == null ? null : emailLog.status.eq(status);
        BooleanExpression recipientFilter = recipientContains == null ? null
                : emailLog.recipient.containsIgnoreCase(recipientContains);

        List<EmailLog> items = queryFactory.selectFrom(emailLog)
                .where(statusFilter, recipientFilter)
                .orderBy(emailLog.createdAt.desc(), emailLog.id.desc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();
        Long totalElements = queryFactory.select(emailLog.count())
                .from(emailLog)
                .where(statusFilter, recipientFilter)
                .fetchOne();
        return new PageImpl<>(items, pageable, totalElements == null ? 0 : totalElements);
    }
}
