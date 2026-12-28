package flower_backend.dto;

import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class InventoryDtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class InventoryItemDto {
        private Long id;
        private String sku;
        private String name;
        private String category;
        private String unit;
        private BigDecimal currentStock;
        private BigDecimal minStockLevel;
        private BigDecimal unitCost;
        private String supplierName;
        private String supplierPhone;
        private LocalDate lastImportDate;
        private LocalDate expiryDate;
        private String notes;
        private boolean lowStock;       // currentStock <= minStockLevel
        private boolean expiringSoon;   // expiryDate <= today + 2 days
        private boolean expired;        // expiryDate < today
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class UpsertInventoryItemRequest {
        private String sku;
        private String name;
        private String category;
        private String unit;
        private BigDecimal initialStock;
        private BigDecimal minStockLevel;
        private BigDecimal unitCost;
        private String supplierName;
        private String supplierPhone;
        private LocalDate lastImportDate;
        private LocalDate expiryDate;
        private String notes;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class StockMovementRequest {
        private Long itemId;
        private String transactionType; // IMPORT | EXPORT | ADJUSTMENT
        private BigDecimal quantity;    // Với IMPORT/EXPORT là số dương; với ADJUSTMENT là tồn kho thực tế mới (newActualStock)
        private BigDecimal unitCost;
        private String supplierName;
        private LocalDate expiryDate;
        private String referenceOrderCode;
        private String reason;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class InventoryTransactionDto {
        private Long id;
        private String transactionCode;
        private Long itemId;
        private String itemSku;
        private String itemName;
        private String unit;
        private String transactionType;
        private BigDecimal quantityChange;
        private BigDecimal stockBefore;
        private BigDecimal stockAfter;
        private BigDecimal unitCost;
        private String supplierName;
        private LocalDate expiryDate;
        private String referenceOrderCode;
        private String reason;
        private String performedByName;
        private String performedByRole;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProductRecipeItemDto {
        private Long id;
        private Long itemId;
        private String itemSku;
        private String itemName;
        private String unit;
        private BigDecimal currentStock;
        private BigDecimal quantityRequired;
        private Integer maxProducibleUnits; // floor(currentStock / quantityRequired)
        private String note;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProductRecipeSummaryDto {
        private Long productId;
        private String productName;
        private String productSku;
        private Integer maxBuildableQuantity; // Giới hạn tối đa làm được dựa trên nguyên liệu yếu nhất
        private List<ProductRecipeItemDto> materials;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class SaveRecipeItemRequest {
        private Long itemId;
        private BigDecimal quantityRequired;
        private String note;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class OrderStockCheckResult {
        private Long orderId;
        private String orderCode;
        private boolean sufficient;
        private List<OrderMaterialRequirementDto> requirements;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class OrderMaterialRequirementDto {
        private Long itemId;
        private String itemSku;
        private String itemName;
        private String unit;
        private BigDecimal requiredTotal;
        private BigDecimal availableStock;
        private BigDecimal shortage;
        private boolean enough;
    }
}