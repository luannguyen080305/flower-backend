package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "flash_sale_items")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FlashSaleItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "flash_sale_id", nullable = false)
    private FlashSale flashSale;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 20)
    private TargetType targetType = TargetType.PRODUCT;

    @Column(name = "target_id")
    private Long targetId;

    @Column(name = "target_name", nullable = false, length = 200)
    private String targetName;

    @Column(name = "stock_limit")
    private Integer stockLimit;

    @Builder.Default
    @Column(name = "sold_count", nullable = false)
    private Integer soldCount = 0;

    public enum TargetType {
        PRODUCT,
        CATEGORY
    }
}