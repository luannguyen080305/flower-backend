package flower_backend.dto;

import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class PromotionDtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class VoucherDto {
        private Long id;
        private String code;
        private String description;
        private String discountType; // PERCENTAGE | FIXED_AMOUNT
        private BigDecimal discountValue;
        private BigDecimal maxDiscountAmount;
        private BigDecimal minOrderValue;
        private Integer usageLimit;
        private Integer usedCount;
        private LocalDateTime startsAt;
        private LocalDateTime expiredAt;
        private String recurrenceType; // NONE | DAILY | WEEKLY
        private String recurrenceDays;
        private String startTimeOfDay;
        private String endTimeOfDay;
        private Boolean isActive;
        private String runtimeStatus; // ACTIVE_NOW | SCHEDULED | OUTSIDE_WINDOW | EXPIRED | EXHAUSTED | DISABLED
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class SaveVoucherRequest {
        private String code;
        private String description;
        private String discountType;
        private BigDecimal discountValue;
        private BigDecimal maxDiscountAmount;
        private BigDecimal minOrderValue;
        private Integer usageLimit;
        private LocalDateTime startsAt;
        private LocalDateTime expiredAt;
        private String recurrenceType;
        private String recurrenceDays;
        private String startTimeOfDay;
        private String endTimeOfDay;
        private Boolean isActive;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class FlashSaleItemDto {
        private Long id;
        private String targetType; // PRODUCT | CATEGORY
        private Long targetId;
        private String targetName;
        private Integer stockLimit;
        private Integer soldCount;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class FlashSaleDto {
        private Long id;
        private String name;
        private String description;
        private String discountType;
        private BigDecimal discountValue;
        private BigDecimal maxDiscountAmount;
        private LocalDateTime startsAt;
        private LocalDateTime endsAt;
        private String recurrenceType;
        private String recurrenceDays;
        private String startTimeOfDay;
        private String endTimeOfDay;
        private Boolean isActive;
        private String runtimeStatus; // LIVE_NOW | SCHEDULED | OUTSIDE_WINDOW | ENDED | DISABLED
        private List<FlashSaleItemDto> items;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class SaveFlashSaleRequest {
        private String name;
        private String description;
        private String discountType;
        private BigDecimal discountValue;
        private BigDecimal maxDiscountAmount;
        private LocalDateTime startsAt;
        private LocalDateTime endsAt;
        private String recurrenceType;
        private String recurrenceDays;
        private String startTimeOfDay;
        private String endTimeOfDay;
        private Boolean isActive;
        private List<FlashSaleItemDto> items;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class VoucherUsageLogDto {
        private Long id;
        private Long voucherId;
        private String voucherCode;
        private Long orderId;
        private String orderCode;
        private String customerName;
        private String customerPhone;
        private BigDecimal orderAmount;
        private BigDecimal discountAmount;
        private LocalDateTime usedAt;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class DiscountPreviewRequest {
        private String voucherCode;
        private BigDecimal orderSubtotal;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class DiscountPreviewResponse {
        private boolean valid;
        private String voucherCode;
        private String message;
        private BigDecimal orderSubtotal;
        private BigDecimal discountAmount;
        private BigDecimal finalAmount;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class TargetOptionDto {
        private String targetType; // PRODUCT | CATEGORY
        private Long targetId;
        private String targetName;
        private BigDecimal basePrice;
    }
}