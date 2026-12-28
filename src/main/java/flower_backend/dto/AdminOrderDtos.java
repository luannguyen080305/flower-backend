package flower_backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class AdminOrderDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderBoardItemDto {
        private Long id;
        private String orderCode;
        private String senderName;
        private String senderPhone;
        private String receiverName;
        private String receiverPhone;
        private String shippingAddress;
        private LocalDateTime deliveryTime;
        private LocalDateTime createdAt;
        private BigDecimal finalAmount;
        private BigDecimal depositAmount;     // Tiền cọc 30%
        private BigDecimal remainingAmount;   // Tiền còn lại thu COD 70%
        private String depositStatus;         // UNPAID | PAID | WAIVED
        private LocalDateTime depositPaidAt;  // Thời điểm xác nhận thu cọc
        private String paymentMethod;
        private String paymentStatus;
        private String status;
        private String deliveryType;          // FAST_90M | PRE_ORDER_3H
        private boolean requirePhotoPreview;
        private boolean isAnonymous;
        private String cardMessage;
        private String bannerMessage;
        private long slaRemainingMinutes;     // Số phút còn lại đến hạn giao
        private String slaLevel;              // OVERDUE | URGENT | WARNING | NORMAL | COMPLETED
        private int itemCount;
        private String itemsSummary;
        private List<String> allowedNextStatuses; // Danh sách trạng thái hợp lệ theo quyền user hiện tại
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderDetailDto {
        private OrderBoardItemDto summary;
        private BigDecimal totalAmount;
        private BigDecimal shippingFee;
        private BigDecimal discountAmount;
        private List<OrderItemDetailDto> items;
        private List<StatusLogDto> logs;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderItemDetailDto {
        private Long id;
        private Long productId;
        private String productName;
        private String thumbnailUrl;
        private String variantName;
        private int quantity;
        private BigDecimal priceAtPurchase;
        private BigDecimal lineTotal;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StatusLogDto {
        private Long id;
        private String fromStatus;
        private String toStatus;
        private String changedByName;
        private String changedByRole;
        private String note;
        private LocalDateTime createdAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateOrderStatusRequest {
        @NotBlank(message = "Trạng thái đích không được để trống")
        private String targetStatus;
        private String note;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderSyncCheckDto {
        private Long latestOrderId;
        private String latestOrderCode;
        private long pendingCount;
        private long totalActiveCount;
        private LocalDateTime serverTime;
    }
}