package flower_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class OrderTrackingDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TimelineStepDto {
        private String key;         // RECEIVED | ARRANGING | PHOTO_APPROVAL | DELIVERING | COMPLETED
        private String label;
        private String state;       // DONE | CURRENT | UPCOMING | SKIPPED
        private LocalDateTime timestamp;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MediaItemDto {
        private Long id;
        private String mediaType;   // FINAL_PREVIEW | DELIVERY_PROOF
        private String signedUrl;   // Link có thời hạn HMAC-SHA256, không lộ thư mục thật
        private LocalDateTime expiresAt;
        private String note;
        private String uploadedByName;
        private LocalDateTime createdAt;
        private boolean active;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ApprovalRecordDto {
        private Long id;
        private Long mediaId;
        private String decision;    // PENDING | APPROVED | REVISION_REQUESTED | AUTO_APPROVED | SUPERSEDED
        private String customerFeedback;
        private String decidedByType;
        private String decidedByName;
        private LocalDateTime decidedAt;
        private boolean autoApproveEnabled;
        private String noticeText;
        private LocalDateTime approvalDeadlineAt;
        private LocalDateTime createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TrackingItemDto {
        private Long id;
        private Long productId;
        private String productName;
        private String thumbnailUrl;
        private String variantName;
        private int quantity;
        private BigDecimal unitPrice;
        private BigDecimal lineTotal;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderTrackingDto {
        private Long id;
        private String orderCode;
        private String status;
        private String statusLabel;
        private String senderName;
        private String senderPhoneMasked;
        private String receiverName;
        private String receiverPhone;
        private String shippingAddress;
        private boolean isAnonymous;
        private String cardMessage;
        private String bannerMessage;
        private LocalDateTime createdAt;
        private LocalDateTime deliveryTime;
        private BigDecimal finalAmount;
        private String paymentMethod;
        private String paymentStatus;
        private boolean requirePhotoPreview;
        private boolean canRespondApproval;
        private ApprovalRecordDto activeApproval;
        private List<TimelineStepDto> timeline;
        private List<TrackingItemDto> items;
        private List<MediaItemDto> previewPhotos;
        private List<MediaItemDto> deliveryProofPhotos;
        private List<ApprovalRecordDto> approvalHistory;
        private LocalDateTime serverTime;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AccountOrderSummaryDto {
        private Long id;
        private String orderCode;
        private String status;
        private String statusLabel;
        private String receiverName;
        private String receiverPhone;
        private LocalDateTime createdAt;
        private LocalDateTime deliveryTime;
        private BigDecimal finalAmount;
        private int itemCount;
        private String itemsSummary;
        private boolean waitingMyApproval;
        private boolean hasDeliveryProof;
        private String thumbnailUrl;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ApprovalDecisionRequest {
        private Long approvalId;
        @Size(max = 1000, message = "Ghi chú không vượt quá 1000 ký tự")
        private String feedback;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RevisionRequest {
        private Long approvalId;
        @NotBlank(message = "Vui lòng nhập nội dung yêu cầu chỉnh sửa")
        @Size(min = 5, max = 1000, message = "Nội dung chỉnh sửa từ 5 đến 1000 ký tự")
        private String feedback;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GuestApproveRequest {
        @NotBlank(message = "Thiếu mã đơn hàng")
        private String orderCode;
        @NotBlank(message = "Thiếu số điện thoại đặt hàng")
        private String phone;
        private Long approvalId;
        @Size(max = 1000, message = "Ghi chú không vượt quá 1000 ký tự")
        private String feedback;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GuestRevisionRequest {
        @NotBlank(message = "Thiếu mã đơn hàng")
        private String orderCode;
        @NotBlank(message = "Thiếu số điện thoại đặt hàng")
        private String phone;
        private Long approvalId;
        @NotBlank(message = "Vui lòng nhập nội dung yêu cầu chỉnh sửa")
        @Size(min = 5, max = 1000, message = "Nội dung chỉnh sửa từ 5 đến 1000 ký tự")
        private String feedback;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminOrderMediaSummaryDto {
        private Long orderId;
        private String orderCode;
        private String status;
        private ApprovalRecordDto activeApproval;
        private List<MediaItemDto> previewPhotos;
        private List<MediaItemDto> deliveryProofPhotos;
        private List<ApprovalRecordDto> approvalHistory;
    }
}