package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_code", nullable = false, unique = true, length = 20)
    private String orderCode;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "sender_name", nullable = false, length = 100)
    private String senderName;

    @Column(name = "sender_phone", nullable = false, length = 15)
    private String senderPhone;

    @Column(name = "receiver_name", nullable = false, length = 100)
    private String receiverName;

    @Column(name = "receiver_phone", nullable = false, length = 15)
    private String receiverPhone;

    @Column(name = "shipping_address", nullable = false, columnDefinition = "TEXT")
    private String shippingAddress;

    @Builder.Default
    @Column(name = "shipping_fee", precision = 15, scale = 0)
    private BigDecimal shippingFee = BigDecimal.ZERO;

    @Column(name = "delivery_time", nullable = false)
    private LocalDateTime deliveryTime;

    @Builder.Default
    @Column(name = "is_anonymous")
    private Boolean isAnonymous = false;

    @Column(name = "card_message", columnDefinition = "TEXT")
    private String cardMessage;

    @Column(name = "banner_message")
    private String bannerMessage;

    @Builder.Default
    @Column(name = "require_photo_preview")
    private Boolean requirePhotoPreview = true;

    @Column(name = "total_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal totalAmount;

    @Builder.Default
    @Column(name = "discount_amount", precision = 15, scale = 0)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "final_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal finalAmount;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method")
    private PaymentMethod paymentMethod = PaymentMethod.VIETQR;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status")
    private PaymentStatus paymentStatus = PaymentStatus.UNPAID;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    private OrderStatus status = OrderStatus.PENDING;

    @Builder.Default
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Builder.Default
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderPreview> previews = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderStatusLog> statusLogs = new ArrayList<>();

    public enum PaymentMethod { VIETQR, COD }
    public enum PaymentStatus { UNPAID, PAID, REFUNDED }
    public enum OrderStatus {
        PENDING,            // Chờ xác nhận
        CONFIRMED,          // Đã xác nhận
        PREPARING,          // Đang cắm
        WAITING_APPROVAL,   // Chờ duyệt ảnh
        READY_FOR_DELIVERY, // Chờ giao
        DELIVERING,         // Đang giao
        COMPLETED,          // Hoàn tất
        CANCELLED           // Đã hủy
    }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_florist_id")
    private User assignedFlorist;

    @Column(name = "approval_token", unique = true, length = 64)
    private String approvalToken;
}