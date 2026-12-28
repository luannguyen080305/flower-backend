package flower_backend.dto;

import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class CustomerCrmDtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CustomerSummaryDto {
        private String customerKey;         // "U-12" (có tài khoản) hoặc "G-0905123456" (khách đặt nhanh)
        private Long userId;                // null nếu là khách chưa đăng ký
        private String customerType;        // "REGISTERED" | "GUEST"
        private String fullName;
        private String phone;
        private String email;
        private String address;
        private String membershipTier;      // STANDARD | SILVER | GOLD | VIP | GUEST
        private String tierName;
        private String qualifiedTierName;   // Hạng tương ứng nếu khách vãng lai đăng ký thành viên
        private int validOrderCount;        // Chỉ tính đơn COMPLETED & PAID
        private int excludedOrderCount;     // Đơn đã hủy / hoàn tiền / chưa hoàn tất
        private BigDecimal validTotalSpent; // Tổng chi tiêu hợp lệ
        private LocalDateTime lastPurchaseAt;
        private int voucherCount;
        private String latestCareNote;
        private String nextTierName;
        private BigDecimal amountToNextTier;
        private BigDecimal nextOrderPerkAmount;
        private boolean freeShippingPerk;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CustomerOrderHistoryDto {
        private Long orderId;
        private String orderCode;
        private String status;
        private String paymentStatus;
        private BigDecimal finalAmount;
        private BigDecimal discountAmount;
        private boolean countedAsValidSpend;
        private String itemsSummary;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class TierLogDto {
        private Long id;
        private String fromTier;
        private String toTier;
        private BigDecimal validSpentSnapshot;
        private String changeType;
        private String reason;
        private String changedByName;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CareNoteDto {
        private Long id;
        private String tag;
        private String noteContent;
        private String createdByName;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class VoucherUsageDto {
        private Long id;
        private String voucherCode;
        private String orderCode;
        private BigDecimal discountAmount;
        private String status;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CustomerDetailDto {
        private CustomerSummaryDto profile;
        private List<CustomerOrderHistoryDto> orders;
        private List<VoucherUsageDto> voucherHistory;
        private List<TierLogDto> tierLogs;
        private List<CareNoteDto> careNotes;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class TierConfigDto {
        private Long id;
        private String tierCode;
        private String tierName;
        private Integer tierOrder;
        private BigDecimal minValidSpent;
        private BigDecimal nextOrderDiscountAmount;
        private BigDecimal minOrderForPerk;
        private Boolean freeShipping;
        private String benefitsDescription;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class UpdateCustomerRequest {
        private String fullName;
        private String phone;
        private String address;
        private String careNotes;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class AddCareNoteRequest {
        private String tag;
        private String noteContent;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class ManualTierChangeRequest {
        private String targetTier;
        private String reason;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class ConvertGuestRequest {
        private String fullName;
        private String email;
        private String address;
    }
}