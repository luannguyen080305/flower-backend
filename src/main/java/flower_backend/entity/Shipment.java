package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "shipments")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Shipment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "carrier_type", nullable = false, length = 30)
    private CarrierType carrierType = CarrierType.INTERNAL;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shipper_id")
    private Shipper shipper;

    @Column(name = "partner_name", length = 100)
    private String partnerName;

    @Column(name = "tracking_code", length = 100)
    private String trackingCode;

    @Column(name = "partner_tracking_url", length = 500)
    private String partnerTrackingUrl;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_status", nullable = false, length = 30)
    private DeliveryStatus deliveryStatus = DeliveryStatus.WAITING_PICKUP;

    @Column(name = "delivery_time_slot", length = 100)
    private String deliveryTimeSlot;

    @Column(name = "delivery_note", length = 500)
    private String deliveryNote;

    @Column(name = "proof_image_url", length = 500)
    private String proofImageUrl;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "assigned_at")
    private LocalDateTime assignedAt;

    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;

    @Builder.Default
    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();

    public enum CarrierType {
        INTERNAL,
        AHAMOVE,
        GRAB_EXPRESS,
        LALAMOVE
    }

    public enum DeliveryStatus {
        WAITING_PICKUP,
        IN_TRANSIT,
        DELIVERED,
        FAILED
    }
}