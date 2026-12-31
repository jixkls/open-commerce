package org.opencommerce.catalog.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.opencommerce.catalog.entity.Product;
import org.opencommerce.catalog.entity.ProductStatus;
import org.opencommerce.catalog.entity.QProduct;
import org.opencommerce.catalog.entity.QProductVariant;

class ProductQueryRepositoryImpl implements ProductQueryRepository {

    private final JPAQueryFactory queryFactory;

    ProductQueryRepositoryImpl(JPAQueryFactory queryFactory) {
        this.queryFactory = queryFactory;
    }

    @Override
    public ProductPageSlice findFiltered(String search, ProductStatus status, UUID categoryId, int page, int size) {
        QProduct product = QProduct.product;
        QProductVariant variant = QProductVariant.productVariant;
        BooleanBuilder predicate = new BooleanBuilder();

        if (status != null) {
            predicate.and(product.status.eq(status));
        }

        if (categoryId != null) {
            predicate.and(product.mainCategoryId.eq(categoryId)
                    .or(product.extraCategoryIds.contains(categoryId)));
        }

        if (search != null && !search.isBlank()) {
            String term = search.trim();
            predicate.and(product.name.containsIgnoreCase(term)
                    .or(product.slug.containsIgnoreCase(term))
                    .or(JPAExpressions.selectOne()
                            .from(variant)
                            .where(variant.productId.eq(product.id)
                                    .and(variant.sku.containsIgnoreCase(term)))
                            .exists()));
        }

        Long total = queryFactory.select(product.count())
                .from(product)
                .where(predicate)
                .fetchOne();
        long totalItems = total == null ? 0L : total;

        List<Product> items = totalItems == 0L
                ? List.of()
                : queryFactory.selectFrom(product)
                        .where(predicate)
                        .orderBy(product.updatedAt.desc(), product.id.desc())
                        .offset((long) page * size)
                        .limit(size)
                        .fetch();

        return new ProductPageSlice(items, totalItems);
    }

    @Override
    public boolean existsByStatusAndCategoryIdIn(ProductStatus status, Collection<UUID> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return false;
        }
        QProduct product = QProduct.product;
        Integer mainMatch = queryFactory.selectOne()
                .from(product)
                .where(product.status.eq(status)
                        .and(product.mainCategoryId.in(categoryIds)))
                .fetchFirst();
        if (mainMatch != null) {
            return true;
        }
        Integer extraMatch = queryFactory.selectOne()
                .from(product)
                .where(product.status.eq(status)
                        .and(product.extraCategoryIds.any().in(categoryIds)))
                .fetchFirst();
        return extraMatch != null;
    }
}
