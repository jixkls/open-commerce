package org.opencommerce.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import org.opencommerce.shared.persistence.BaseEntity;

@Entity
@Table(name = "product_image")
public class ProductImage extends BaseEntity {

    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;

    @Column(name = "storage_key", nullable = false, updatable = false, length = 500)
    private String storageKey;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "alt_text")
    private String altText;

    protected ProductImage() {
    }

    public ProductImage(UUID productId, String storageKey, int displayOrder, String altText) {
        this.productId = productId;
        this.storageKey = storageKey;
        this.displayOrder = displayOrder;
        this.altText = blankToNull(altText);
    }

    public void updateAltText(String altText) {
        this.altText = blankToNull(altText);
    }

    public void updateDisplayOrder(int displayOrder) {
        this.displayOrder = displayOrder;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    public String getAltText() {
        return altText;
    }
}
