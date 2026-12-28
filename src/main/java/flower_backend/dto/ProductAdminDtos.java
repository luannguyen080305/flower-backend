package flower_backend.dto;

import lombok.*;
import java.math.BigDecimal;
import java.util.List;

public class ProductAdminDtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CategoryDto {
        private Long id;
        private String name;
        private String slug;
        private String description;
        private Integer displayOrder;
        private Boolean isActive;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProductImageDto {
        private Long id;
        private String imageUrl;
        private Integer sortOrder;
        private Boolean isPrimary;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProductVariantDto {
        private Long id;
        private String variantName;
        private String skuSuffix;
        private BigDecimal price;
        private BigDecimal salePrice;
        private Integer stock;
        private Integer sortOrder;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProductAdminDto {
        private Long id;
        private String sku;
        private String name;
        private String slug;
        private Long categoryId;
        private String categoryName;
        private BigDecimal price;
        private BigDecimal salePrice;
        private Integer stock;
        private String description;
        private String thumbnailUrl;
        private String occasion;
        private String style;
        private String flowerType;
        private String colorTone;
        private String availabilityStatus;
        private Integer prepTimeMinutes;
        private Integer dailyCapacity;
        private Boolean isActive;
        private List<ProductImageDto> images;
        private List<ProductVariantDto> variants;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class UpsertProductRequest {
        private String sku;
        private String name;
        private String slug;
        private Long categoryId;
        private BigDecimal price;
        private BigDecimal salePrice;
        private Integer stock;
        private String description;
        private String occasion;
        private String style;
        private String flowerType;
        private String colorTone;
        private String availabilityStatus;
        private Integer prepTimeMinutes;
        private Integer dailyCapacity;
        private List<ProductImageDto> images;
        private List<ProductVariantDto> variants;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class QuickStatusRequest {
        private String availabilityStatus;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class AttributeRequest {
        private String attrType;
        private String attrValue;
    }
}