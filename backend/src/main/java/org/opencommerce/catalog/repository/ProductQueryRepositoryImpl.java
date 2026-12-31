package org.opencommerce.catalog.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.opencommerce.catalog.dto.StoreProductSort;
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
    public ProductPageSlice findPublicCatalog(PublicCatalogFilter filter, int page, int size) {
        if (filter.reachableCategoryIds() == null || filter.reachableCategoryIds().isEmpty()) {
            return new ProductPageSlice(List.of(), 0L);
        }
        if (filter.categoryFilterIds() != null && filter.categoryFilterIds().isEmpty()) {
            return new ProductPageSlice(List.of(), 0L);
        }

        QProduct product = QProduct.product;
        QProductVariant variant = QProductVariant.productVariant;

        BooleanBuilder predicate = new BooleanBuilder()
                .and(product.status.eq(ProductStatus.ACTIVE))
                .and(product.mainCategoryId.in(filter.reachableCategoryIds()));

        if (filter.categoryFilterIds() != null) {
            predicate.and(product.mainCategoryId.in(filter.categoryFilterIds())
                    .or(product.extraCategoryIds.any().in(filter.categoryFilterIds())));
        }

        if (filter.search() != null && !filter.search().isBlank()) {
            predicate.and(product.name.containsIgnoreCase(filter.search().trim()));
        }

        BooleanBuilder variantMatch = new BooleanBuilder()
                .and(variant.productId.eq(product.id))
                .and(variant.active.isTrue())
                .and(variant.price.isNotNull());
        if (filter.minPrice() != null) {
            variantMatch.and(variant.price.goe(filter.minPrice()));
        }
        if (filter.maxPrice() != null) {
            variantMatch.and(variant.price.loe(filter.maxPrice()));
        }
        predicate.and(JPAExpressions.selectOne().from(variant).where(variantMatch).exists());

        Long total = queryFactory.select(product.count())
                .from(product)
                .where(predicate)
                .fetchOne();
        long totalItems = total == null ? 0L : total;
        if (totalItems == 0L) {
            return new ProductPageSlice(List.of(), 0L);
        }

        StoreProductSort sort = filter.sort() == null ? StoreProductSort.NEWEST : filter.sort();
        List<Product> items = switch (sort) {
            case NEWEST -> queryFactory.selectFrom(product)
                    .where(predicate)
                    .orderBy(product.createdAt.desc(), product.id.desc())
                    .offset((long) page * size)
                    .limit(size)
                    .fetch();
            case NAME_ASC -> queryFactory.selectFrom(product)
                    .where(predicate)
                    .orderBy(product.name.lower().asc(), product.id.asc())
                    .offset((long) page * size)
                    .limit(size)
                    .fetch();
            case PRICE_ASC, PRICE_DESC -> fetchOrderedByMinPrice(product, variant, predicate, sort, page, size);
        };

        return new ProductPageSlice(items, totalItems);
    }

    private List<Product> fetchOrderedByMinPrice(
            QProduct product,
            QProductVariant variant,
            BooleanBuilder predicate,
            StoreProductSort sort,
            int page,
            int size) {
        List<UUID> pageIds = queryFactory.select(product.id)
                .from(product)
                .join(variant).on(variant.productId.eq(product.id)
                        .and(variant.active.isTrue())
                        .and(variant.price.isNotNull()))
                .where(predicate)
                .groupBy(product.id)
                .orderBy(
                        sort == StoreProductSort.PRICE_ASC ? variant.price.min().asc() : variant.price.min().desc(),
                        product.id.asc())
                .offset((long) page * size)
                .limit(size)
                .fetch();
        if (pageIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, Product> byId = queryFactory.selectFrom(product)
                .where(product.id.in(pageIds))
                .fetch()
                .stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        List<Product> ordered = new ArrayList<>(pageIds.size());
        for (UUID id : pageIds) {
            Product item = byId.get(id);
            if (item != null) {
                ordered.add(item);
            }
        }
        return ordered;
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
