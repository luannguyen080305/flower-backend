package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "inventory_transactions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class InventoryTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_code", nullable = false, unique = true, length = 40)
    private String transactionCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_id", nullable = false)
    private InventoryItem item;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, length = 30)
    private TransactionType transactionType;

    @Column(name = "quantity_change", nullable = false, precision = 12, scale = 2)
    private BigDecimal quantityChange;

    @Column(name = "stock_before", nullable = false, precision = 12, scale = 2)
    private BigDecimal stockBefore;

    @Column(name = "stock_after", nullable = false, precision = 12, scale = 2)
    private BigDecimal stockAfter;

    @Column(name = "unit_cost", precision = 12, scale = 2)
    private BigDecimal unitCost;

    @Column(name = "supplier_name", length = 150)
    private String supplierName;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(name = "reference_order_code", length = 50)
    private String referenceOrderCode;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "performed_by_id")
    private Long performedById;

    @Column(name = "performed_by_name", length = 120)
    private String performedByName;

    @Column(name = "performed_by_role", length = 30)
    private String performedByRole;

    @Builder.Default
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public enum TransactionType {
        IMPORT,       // Phiếu nhập kho (+)
        EXPORT,       // Phiếu xuất kho thủ công (-)
        ADJUSTMENT,   // Điều chỉnh kiểm kê / hủy hoa héo (+/-)
        ORDER_DEDUCT  // Xuất kho theo định mức đơn hàng (-)
    }
}