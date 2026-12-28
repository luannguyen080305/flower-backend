package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "membership_tier_configs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MembershipTierConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tier_code", nullable = false, unique = true, length = 30)
    private String tierCode;

    @Column(name = "tier_name", nullable = false, length = 80)
    private String tierName;

    @Column(name = "tier_order", nullable = false)
    private Integer tierOrder;

    @Column(name = "min_valid_spent", nullable = false, precision = 14, scale = 2)
    private BigDecimal minValidSpent;

    @Column(name = "next_order_discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal nextOrderDiscountAmount;

    @Column(name = "min_order_for_perk", nullable = false, precision = 12, scale = 2)
    private BigDecimal minOrderForPerk;

    @Builder.Default
    @Column(name = "free_shipping", nullable = false)
    private Boolean freeShipping = false;

    @Column(name = "benefits_description", length = 500)
    private String benefitsDescription;
}