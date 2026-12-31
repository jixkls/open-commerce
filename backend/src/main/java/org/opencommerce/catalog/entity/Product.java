package org.opencommerce.catalog.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.envers.AuditJoinTable;
import org.hibernate.envers.Audited;
import org.opencommerce.shared.persistence.BaseEntity;

@Entity
@Audited
@Table(name = "product")
public class Product extends BaseEntity {

    @Column(name = "main_category_id", nullable = false)
    private UUID mainCategoryId;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "product_category", joinColumns = @JoinColumn(name = "product_id"))
    @AuditJoinTable(name = "product_category_aud")
    @Column(name = "category_id", nullable = false)
    private Set<UUID> extraCategoryIds = new HashSet<>();

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String slug;

    @Column(name = "description_html")
    private String descriptionHtml;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProductStatus status = ProductStatus.DRAFT;

    @Column(name = "seo_title")
    private String seoTitle;

    @Column(name = "seo_description", length = 500)
    private String seoDescription;

    @Column(length = 8)
    private String ncm;

    @Column(name = "origin_code", length = 1)
    private String originCode;

    @Column(name = "default_cfop", length = 4)
    private String defaultCfop;

    @Column(name = "cst_csosn", length = 3)
    private String cstCsosn;

    @Column(name = "c_class_trib", length = 20)
    private String cClassTrib;

    public void updateDetails(
            UUID mainCategoryId,
            Set<UUID> extraCategoryIds,
            String name,
            String slug,
            String sanitizedDescriptionHtml,
            String seoTitle,
            String seoDescription,
            String ncm,
            String originCode,
            String defaultCfop,
            String cstCsosn,
            String cClassTrib) {
        this.mainCategoryId = mainCategoryId;
        this.name = name.strip();
        this.slug = slug;
        this.descriptionHtml = blankToNull(sanitizedDescriptionHtml);
        this.seoTitle = blankToNull(seoTitle);
        this.seoDescription = blankToNull(seoDescription);
        this.ncm = blankToNull(ncm);
        this.originCode = blankToNull(originCode);
        this.defaultCfop = blankToNull(defaultCfop);
        this.cstCsosn = blankToNull(cstCsosn);
        this.cClassTrib = blankToNull(cClassTrib);

        Set<UUID> desired = new HashSet<>(extraCategoryIds == null ? Set.of() : extraCategoryIds);
        desired.remove(mainCategoryId);
        if (!this.extraCategoryIds.equals(desired)) {
            this.extraCategoryIds.retainAll(desired);
            this.extraCategoryIds.addAll(desired);
        }
    }

    public void changeStatus(ProductStatus status) {
        this.status = status;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    public UUID getMainCategoryId() {
        return mainCategoryId;
    }

    public Set<UUID> getExtraCategoryIds() {
        return Collections.unmodifiableSet(extraCategoryIds);
    }

    public String getName() {
        return name;
    }

    public String getSlug() {
        return slug;
    }

    public String getDescriptionHtml() {
        return descriptionHtml;
    }

    public ProductStatus getStatus() {
        return status;
    }

    public String getSeoTitle() {
        return seoTitle;
    }

    public String getSeoDescription() {
        return seoDescription;
    }

    public String getNcm() {
        return ncm;
    }

    public String getOriginCode() {
        return originCode;
    }

    public String getDefaultCfop() {
        return defaultCfop;
    }

    public String getCstCsosn() {
        return cstCsosn;
    }

    public String getcClassTrib() {
        return cClassTrib;
    }
}
