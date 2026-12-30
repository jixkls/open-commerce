package org.opencommerce.identity.repository;

import com.querydsl.jpa.impl.JPAQueryFactory;
import java.time.Instant;
import org.opencommerce.identity.entity.QLoginLockout;
import org.springframework.transaction.annotation.Transactional;

class LoginLockoutPurgeRepositoryImpl implements LoginLockoutPurgeRepository {

    private final JPAQueryFactory queryFactory;

    LoginLockoutPurgeRepositoryImpl(JPAQueryFactory queryFactory) {
        this.queryFactory = queryFactory;
    }

    @Override
    @Transactional
    public long deleteUpdatedBefore(Instant threshold) {
        QLoginLockout loginLockout = QLoginLockout.loginLockout;
        return queryFactory.delete(loginLockout).where(loginLockout.updatedAt.before(threshold)).execute();
    }
}
