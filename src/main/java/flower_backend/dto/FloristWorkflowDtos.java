package flower_backend.dto;

import lombok.*;
import java.time.LocalDateTime;
import java.util.List;

public class FloristWorkflowDtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class FloristStaffDto {
        private Long id;
        private String fullName;
        private String email;
        private String role;
        private long activeTaskCount;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PreviewHistoryDto {
        private Long id;
        private String imageUrl;
        private Integer versionNumber;
        private String status;
        private String uploadedByName;
        private String customerFeedback;
        private LocalDateTime createdAt;
        private LocalDateTime reviewedAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class FloristTaskDto {
        private Long orderId;
        private String orderCode;
        private String status;
        private String receiverName;
        private String receiverPhone;
        private LocalDateTime deliveryTime;
        private long slaRemainingMinutes;
        private boolean requirePhotoPreview;
        private String cardMessage;
        private String bannerMessage;
        private String approvalToken;

        // Thông tin mẫu hoa khách đặt
        private String sampleProductName;
        private String sampleImageUrl;
        private String itemsSummary;

        // Thợ cắm hoa phụ trách
        private Long assignedFloristId;
        private String assignedFloristName;

        // Ảnh thành phẩm & thời gian tự động duyệt 15p
        private PreviewHistoryDto latestPreview;
        private List<PreviewHistoryDto> previewHistory;
        private LocalDateTime autoApproveAt;
        private boolean canCurrentUserEdit;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class AssignFloristRequest {
        private Long floristId;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CustomerReviewRequest {
        private boolean approved;
        private String feedback;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PublicOrderPreviewDto {
        private String orderCode;
        private String receiverName;
        private LocalDateTime deliveryTime;
        private String cardMessage;
        private String bannerMessage;
        private String sampleProductName;
        private String sampleImageUrl;
        private String itemsSummary;
        private String orderStatus;
        private PreviewHistoryDto latestPreview;
        private LocalDateTime autoApproveAt;
    }
}