package flower_backend.dto;

import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class ShippingDtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ShipperDto {
        private Long id;
        private String fullName;
        private String phone;
        private String vehiclePlate;
        private String areaNote;
        private String status; // AVAILABLE | DELIVERING | OFFLINE
        private Boolean isActive;
        private int activeDeliveriesCount;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class SaveShipperRequest {
        private String fullName;
        private String phone;
        private String vehiclePlate;
        private String areaNote;
        private String status;
        private Boolean isActive;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ShipmentLogDto {
        private Long id;
        private String fromStatus;
        private String toStatus;
        private String note;
        private String proofImageUrl;
        private String actorName;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ShipmentItemDto {
        private Long shipmentId;
        private Long orderId;
        private String orderCode;
        private String orderStatus;
        private String paymentStatus;
        private BigDecimal finalAmount;
        private String recipientName;
        private String recipientPhone;
        private String deliveryAddress;
        private String deliveryTimeSlot;
        private String deliveryNote;
        private String itemsSummary;

        // Điều phối vận chuyển
        private String carrierType; // INTERNAL | AHAMOVE | GRAB_EXPRESS | LALAMOVE
        private Long shipperId;
        private String shipperName;
        private String shipperPhone;
        private String partnerName;
        private String trackingCode;
        private String partnerTrackingUrl;

        // Trạng thái & bằng chứng giao hàng
        private String deliveryStatus; // WAITING_PICKUP | IN_TRANSIT | DELIVERED | FAILED
        private String proofImageUrl;
        private String failureReason;
        private LocalDateTime assignedAt;
        private LocalDateTime deliveredAt;
        private List<ShipmentLogDto> logs;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class AssignShipmentRequest {
        private String carrierType; // INTERNAL | AHAMOVE | GRAB_EXPRESS | LALAMOVE
        private Long shipperId;
        private String partnerName;
        private String trackingCode;
        private String partnerTrackingUrl;
        private String deliveryTimeSlot;
        private String deliveryNote;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class UpdateDeliveryStatusRequest {
        private String deliveryStatus; // WAITING_PICKUP | IN_TRANSIT | DELIVERED | FAILED
        private String proofImageUrl;
        private String failureReason;
        private String note;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class PartnerWebhookPayload {
        private String trackingCode;
        private String partnerStatus; // PICKED_UP | IN_TRANSIT | COMPLETED | DELIVERED | CANCELLED | FAILED
        private String proofImageUrl;
        private String note;
    }
}