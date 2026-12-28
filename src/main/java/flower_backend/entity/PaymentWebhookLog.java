package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payment_webhook_logs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PaymentWebhookLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String provider; // SEPAY | PAYOS

    @Column(name = "transaction_code", length = 100)
    private String transactionCode;

    @Column(name = "extracted_order_code", length = 50)
    private String extractedOrderCode;

    @Column(name = "received_amount", precision = 15, scale = 0)
    private BigDecimal receivedAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "process_status", nullable = false, length = 30)
    private WebhookProcessStatus processStatus;

    @Column(name = "signature_header", length = 255)
    private String signatureHeader;

    @Column(name = "raw_payload", columnDefinition = "TEXT")
    private String rawPayload;

    @Column(length = 500)
    private String message;

    @Builder.Default
    @Column(name = "received_at", updatable = false)
    private LocalDateTime receivedAt = LocalDateTime.now();

    public enum WebhookProcessStatus {
        PROCESSED,
        DUPLICATE_IGNORED,
        INVALID_SIGNATURE,
        ORDER_NOT_FOUND,
        ERROR
    }
}