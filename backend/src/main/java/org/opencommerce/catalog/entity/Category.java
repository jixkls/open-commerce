package org.opencommerce.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.envers.Audited;
import org.opencommerce.shared.persistence.BaseEntity;

@Entity
@Audited
@Table(name = "category")
public class Category extends BaseEntity {

    private UUID parentId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String slug;

    @Column(nullable = false)
    private int displayOrder;

    private String seoTitle;

    @Column(length = 500)
    private String seoDescription;

    @Column(nullable = false)
    private boolean active;

    public void update(UUID parentId, String name, String slug, int displayOrder, String seoTitle,
            String seoDescription, boolean active) {
        this.parentId = parentId;
        this.name = name.strip();
        this.slug = slug;
        this.displayOrder = displayOrder;
        this.seoTitle = blankToNull(seoTitle);
        this.seoDescription = blankToNull(seoDescription);
        this.active = active;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    public UUID getParentId() {
        return parentId;
    }

    public String getName() {
        return name;
    }

    public String getSlug() {
        return slug;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    public String getSeoTitle() {
        return seoTitle;
    }

    public String getSeoDescription() {
        return seoDescription;
    }

    public boolean isActive() {
        return active;
    }
}
