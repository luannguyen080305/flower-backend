package flower_backend.dto;

import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class PaymentDtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PaymentTransactionDto {
        private Long id;
        private Long orderId;
        private String orderCode;
        private String customerName;
        private String customerPhone;
        private String transactionCode;
        private String gateway;
        private String paymentMethod;
        private BigDecimal expectedAmount;
        private BigDecimal paidAmount;
        private BigDecimal refundedAmount;
        private BigDecimal discrepancyAmount; // paidAmount - expectedAmount
        private String status; // PENDING | SUCCESS | FAILED | REFUNDED
        private String reconciliationStatus; // UNRECONCILED | MATCHED | UNDERPAID | OVERPAID | UNMATCHED
        private String bankAccountNo;
        private String transferContent;
        private LocalDateTime paidAt;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class WebhookLogDto {
        private Long id;
        private String provider;
        private String transactionCode;
        private String extractedOrderCode;
        private BigDecimal receivedAmount;
        private String processStatus;
        private String signatureHeader;
        private String rawPayload;
        private String message;
        private LocalDateTime receivedAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AdjustmentLogDto {
        private Long id;
        private String actionType;
        private String previousStatus;
        private String newStatus;
        private BigDecimal adjustmentAmount;
        private String reason;
        private String performedBy;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PaymentDetailDto {
        private PaymentTransactionDto transaction;
        private List<WebhookLogDto> webhookLogs;
        private List<AdjustmentLogDto> adjustmentLogs;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class GatewayWebhookRequest {
        private String provider; // SEPAY | PAYOS
        private String transactionCode; // Mã giao dịch ngân hàng / PayOS (duy nhất)
        private String orderCode; // Mã đơn (hoặc nằm trong transferContent)
        private String transferContent; // Nội dung chuyển khoản VD: "Thanh toan FC89A12B"
        private BigDecimal amount;
        private String bankAccountNo;
        private String status; // PAID | SUCCESS | FAILED
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class ControlledAdjustmentRequest {
        private String actionType; // REFUND | RECONCILE_CONFIRM | MARK_FAILED
        private BigDecimal adjustmentAmount;
        private String reason;
    }
}