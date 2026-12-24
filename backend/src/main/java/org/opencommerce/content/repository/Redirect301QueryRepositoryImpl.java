package org.opencommerce.content.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.List;
import java.util.UUID;
import org.opencommerce.content.entity.QRedirect301;
import org.opencommerce.content.entity.Redirect301;
import org.springframework.transaction.annotation.Transactional;

class Redirect301QueryRepositoryImpl implements Redirect301QueryRepository {

    private final JPAQueryFactory queryFactory;

    Redirect301QueryRepositoryImpl(JPAQueryFactory queryFactory) {
        this.queryFactory = queryFactory;
    }

    @Override
    public List<Redirect301> findAllFiltered(String search, Boolean active) {
        QRedirect301 redirect = QRedirect301.redirect301;
        BooleanBuilder predicate = new BooleanBuilder();

        if (active != null) {
            predicate.and(redirect.active.eq(active));
        }

        if (search != null && !search.isBlank()) {
            String term = search.trim();
            predicate.and(redirect.sourcePath.containsIgnoreCase(term)
                    .or(redirect.targetPath.containsIgnoreCase(term)));
        }

        return queryFactory.selectFrom(redirect)
                .where(predicate)
                .orderBy(redirect.createdAt.desc(), redirect.sourcePath.asc())
                .fetch();
    }

    @Override
    public boolean existsActiveWithSourcePath(String sourcePath, UUID excludeId) {
        QRedirect301 redirect = QRedirect301.redirect301;
        BooleanBuilder predicate = new BooleanBuilder()
                .and(redirect.active.isTrue())
                .and(redirect.sourcePath.eq(sourcePath));
        if (excludeId != null) {
            predicate.and(redirect.id.ne(excludeId));
        }
        return queryFactory.selectOne().from(redirect).where(predicate).fetchFirst() != null;
    }

    @Override
    public boolean existsActiveWithTargetPathname(String pathname, UUID excludeId) {
        QRedirect301 redirect = QRedirect301.redirect301;
        BooleanBuilder predicate = new BooleanBuilder()
                .and(redirect.active.isTrue())
                .and(targetMatchesPathname(redirect, pathname));
        if (excludeId != null) {
            predicate.and(redirect.id.ne(excludeId));
        }
        return queryFactory.selectOne().from(redirect).where(predicate).fetchFirst() != null;
    }

    @Override
    public boolean existsActiveRuleMapping(String sourcePath, String targetPathname, UUID excludeId) {
        QRedirect301 redirect = QRedirect301.redirect301;
        BooleanBuilder predicate = new BooleanBuilder()
                .and(redirect.active.isTrue())
                .and(redirect.sourcePath.eq(sourcePath))
                .and(targetMatchesPathname(redirect, targetPathname));
        if (excludeId != null) {
            predicate.and(redirect.id.ne(excludeId));
        }
        return queryFactory.selectOne().from(redirect).where(predicate).fetchFirst() != null;
    }

    @Override
    @Transactional
    public long incrementHitCountIfActive(UUID id) {
        QRedirect301 redirect = QRedirect301.redirect301;
        return queryFactory.update(redirect)
                .set(redirect.hitCount, redirect.hitCount.add(1L))
                .where(redirect.id.eq(id), redirect.active.isTrue())
                .execute();
    }

    private static BooleanExpression targetMatchesPathname(QRedirect301 redirect, String pathname) {
        return redirect.targetPath.eq(pathname)
                .or(redirect.targetPath.startsWith(pathname + "?"));
    }
}
