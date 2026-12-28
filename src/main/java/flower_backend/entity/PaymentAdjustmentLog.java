package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payment_adjustment_logs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PaymentAdjustmentLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "transaction_id", nullable = false)
    private PaymentTransaction transaction;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 30)
    private AdjustmentAction actionType;

    @Column(name = "previous_status", nullable = false, length = 30)
    private String previousStatus;

    @Column(name = "new_status", nullable = false, length = 30)
    private String newStatus;

    @Builder.Default
    @Column(name = "adjustment_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal adjustmentAmount = BigDecimal.ZERO;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "performed_by", nullable = false, length = 120)
    private String performedBy;

    @Builder.Default
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public enum AdjustmentAction {
        REFUND,
        RECONCILE_CONFIRM,
        MARK_FAILED
    }
}