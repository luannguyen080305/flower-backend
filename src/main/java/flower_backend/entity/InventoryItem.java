package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "inventory_items")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class InventoryItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String sku;

    @Column(nullable = false, length = 150)
    private String name;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MaterialCategory category = MaterialCategory.FRESH_FLOWER;

    @Column(nullable = false, length = 30)
    private String unit;

    @Builder.Default
    @Column(name = "current_stock", nullable = false, precision = 12, scale = 2)
    private BigDecimal currentStock = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "min_stock_level", nullable = false, precision = 12, scale = 2)
    private BigDecimal minStockLevel = new BigDecimal("10.00");

    @Builder.Default
    @Column(name = "unit_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitCost = BigDecimal.ZERO;

    @Column(name = "supplier_name", length = 150)
    private String supplierName;

    @Column(name = "supplier_phone", length = 30)
    private String supplierPhone;

    @Column(name = "last_import_date")
    private LocalDate lastImportDate;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(length = 300)
    private String notes;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Builder.Default
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Builder.Default
    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public enum MaterialCategory {
        FRESH_FLOWER, // Hoa tươi
        ACCESSORY,    // Phụ kiện (thiệp, nơ, topper...)
        PACKAGING,    // Bao bì, giấy gói, giỏ, hộp
        TOOL          // Vật tư cắm hoa (xốp, kẽm, băng keo...)
    }
}