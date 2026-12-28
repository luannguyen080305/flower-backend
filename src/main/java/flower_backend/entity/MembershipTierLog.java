package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "membership_tier_logs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MembershipTierLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "from_tier", nullable = false, length = 30)
    private String fromTier;

    @Column(name = "to_tier", nullable = false, length = 30)
    private String toTier;

    @Column(name = "valid_spent_snapshot", nullable = false, precision = 14, scale = 2)
    private BigDecimal validSpentSnapshot;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, length = 30)
    private TierChangeType changeType = TierChangeType.AUTO_UPGRADE;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "changed_by_name", length = 120)
    private String changedByName;

    @Builder.Default
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public enum TierChangeType {
        AUTO_UPGRADE,
        MANUAL_ADJUST
    }
}