package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "vouchers")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Voucher {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(length = 300)
    private String description;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "discount_type", nullable = false, length = 20)
    private DiscountType discountType = DiscountType.FIXED_AMOUNT;

    @Column(name = "discount_value", nullable = false, precision = 15, scale = 0)
    private BigDecimal discountValue;

    @Column(name = "max_discount_amount", precision = 15, scale = 0)
    private BigDecimal maxDiscountAmount;

    @Builder.Default
    @Column(name = "min_order_value", precision = 15, scale = 0)
    private BigDecimal minOrderValue = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "usage_limit", nullable = false)
    private Integer usageLimit = 100;

    @Builder.Default
    @Column(name = "used_count", nullable = false)
    private Integer usedCount = 0;

    @Column(name = "starts_at")
    private LocalDateTime startsAt;

    @Column(name = "expired_at")
    private LocalDateTime expiredAt;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "recurrence_type", nullable = false, length = 20)
    private RecurrenceType recurrenceType = RecurrenceType.NONE;

    @Column(name = "recurrence_days", length = 60)
    private String recurrenceDays; // VD: "MONDAY,FRIDAY" hoặc "SATURDAY,SUNDAY"

    @Column(name = "start_time_of_day", length = 10)
    private String startTimeOfDay; // VD: "08:00"

    @Column(name = "end_time_of_day", length = 10)
    private String endTimeOfDay;   // VD: "22:00"

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    public enum DiscountType {
        PERCENTAGE,
        FIXED_AMOUNT
    }

    public enum RecurrenceType {
        NONE,
        DAILY,
        WEEKLY
    }
}