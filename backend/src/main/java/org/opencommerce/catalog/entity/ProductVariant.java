package org.opencommerce.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import org.opencommerce.shared.persistence.BaseEntity;

@Entity
@Audited
@Table(name = "product_variant")
public class ProductVariant extends BaseEntity {

    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;

    @Column(nullable = false, length = 100)
    private String sku;

    @Column(length = 14)
    private String gtin;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "option_values", nullable = false)
    private String optionValuesJson;

    @Column(precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "compare_at_price", precision = 12, scale = 2)
    private BigDecimal compareAtPrice;

    @Column(name = "weight_grams")
    private Integer weightGrams;

    @Column(name = "height_cm")
    private Integer heightCm;

    @Column(name = "width_cm")
    private Integer widthCm;

    @Column(name = "length_cm")
    private Integer lengthCm;

    @Column(nullable = false)
    private boolean active;

    protected ProductVariant() {
    }

    public ProductVariant(
            UUID productId,
            String sku,
            String gtin,
            String optionValuesJson,
            BigDecimal price,
            BigDecimal compareAtPrice,
            Integer weightGrams,
            Integer heightCm,
            Integer widthCm,
            Integer lengthCm,
            boolean active) {
        this.productId = productId;
        update(sku, gtin, optionValuesJson, price, compareAtPrice, weightGrams, heightCm, widthCm, lengthCm, active);
    }

    public void update(
            String sku,
            String gtin,
            String optionValuesJson,
            BigDecimal price,
            BigDecimal compareAtPrice,
            Integer weightGrams,
            Integer heightCm,
            Integer widthCm,
            Integer lengthCm,
            boolean active) {
        this.sku = sku.strip();
        this.gtin = blankToNull(gtin);
        this.optionValuesJson = optionValuesJson == null || optionValuesJson.isBlank() ? "{}" : optionValuesJson;
        this.price = normalizeAmount(price);
        this.compareAtPrice = normalizeAmount(compareAtPrice);
        this.weightGrams = weightGrams;
        this.heightCm = heightCm;
        this.widthCm = widthCm;
        this.lengthCm = lengthCm;
        this.active = active;
    }

    private static BigDecimal normalizeAmount(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.UNNECESSARY);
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

    public String getSku() {
        return sku;
    }

    public String getGtin() {
        return gtin;
    }

    public String getOptionValuesJson() {
        return optionValuesJson;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public BigDecimal getCompareAtPrice() {
        return compareAtPrice;
    }

    public Integer getWeightGrams() {
        return weightGrams;
    }

    public Integer getHeightCm() {
        return heightCm;
    }

    public Integer getWidthCm() {
        return widthCm;
    }

    public Integer getLengthCm() {
        return lengthCm;
    }

    public boolean isActive() {
        return active;
    }
}
