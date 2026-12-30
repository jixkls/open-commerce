package org.opencommerce.identity.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.Tuple;
import com.querydsl.core.types.Predicate;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.opencommerce.identity.AdminRole;
import org.opencommerce.identity.entity.AdminUser;
import org.opencommerce.identity.entity.QAdminUser;
import org.springframework.stereotype.Repository;

@Repository
public class AdminUserQueries {

    public record TargetState(AdminRole role, boolean active) {
    }

    private static final QAdminUser ADMIN_USER = QAdminUser.adminUser;

    private final JPAQueryFactory queryFactory;

    public AdminUserQueries(JPAQueryFactory queryFactory) {
        this.queryFactory = queryFactory;
    }

    public List<UUID> searchIds(Collection<AdminRole> roles, Boolean active, long offset, int limit) {
        if (roles.isEmpty()) {
            return List.of();
        }
        return queryFactory.select(ADMIN_USER.id)
                .from(ADMIN_USER)
                .where(matching(roles, active))
                .orderBy(ADMIN_USER.name.asc(), ADMIN_USER.email.asc(), ADMIN_USER.id.asc())
                .offset(offset)
                .limit(limit)
                .fetch();
    }

    public long count(Collection<AdminRole> roles, Boolean active) {
        if (roles.isEmpty()) {
            return 0;
        }
        Long total = queryFactory.select(ADMIN_USER.count())
                .from(ADMIN_USER)
                .where(matching(roles, active))
                .fetchOne();
        return total == null ? 0 : total;
    }

    public Optional<TargetState> findStateById(UUID id) {
        Tuple tuple = queryFactory.select(ADMIN_USER.role, ADMIN_USER.active)
                .from(ADMIN_USER)
                .where(ADMIN_USER.id.eq(id))
                .fetchOne();
        if (tuple == null) {
            return Optional.empty();
        }
        return Optional.of(new TargetState(tuple.get(ADMIN_USER.role), Boolean.TRUE.equals(tuple.get(ADMIN_USER.active))));
    }

    public Optional<AdminUser> lockById(UUID id) {
        return Optional.ofNullable(queryFactory.selectFrom(ADMIN_USER)
                .where(ADMIN_USER.id.eq(id))
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .fetchOne());
    }

    public Optional<AdminUser> lockByEmail(String email) {
        return Optional.ofNullable(queryFactory.selectFrom(ADMIN_USER)
                .where(ADMIN_USER.email.eq(AdminUser.normalizeEmail(email)))
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .fetchOne());
    }

    public List<AdminUser> lockActiveAdmins() {
        return queryFactory.selectFrom(ADMIN_USER)
                .where(ADMIN_USER.role.eq(AdminRole.ADMIN), ADMIN_USER.active.isTrue())
                .orderBy(ADMIN_USER.id.asc())
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .fetch();
    }

    private static Predicate matching(Collection<AdminRole> roles, Boolean active) {
        BooleanBuilder where = new BooleanBuilder();
        where.and(ADMIN_USER.role.in(roles));
        if (active != null) {
            where.and(ADMIN_USER.active.eq(active));
        }
        return where;
    }
}
