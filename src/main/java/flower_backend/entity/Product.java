package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "products")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, unique = true, length = 220)
    private String slug;

    @Column(nullable = false, precision = 15, scale = 0)
    private BigDecimal price;

    @Column(name = "sale_price", precision = 15, scale = 0)
    private BigDecimal salePrice;

    private Integer stock = 10;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_sla")
    private DeliverySla deliverySla = DeliverySla.FAST_90M;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "thumbnail_url", length = 500)
    private String thumbnailUrl;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
    @Column(unique = true, length = 50)
    private String sku;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @Column(length = 100)
    private String occasion;

    @Column(length = 100)
    private String style;

    @Column(name = "flower_type", length = 150)
    private String flowerType;

    @Column(name = "color_tone", length = 100)
    private String colorTone;

    @Column(name = "max_order_quantity")
    private Integer maxOrderQuantity = 10;

    @Column(name = "gallery_images", columnDefinition = "TEXT")
    private String galleryImages;

    @Column(name = "delivery_estimate", length = 80)
    private String deliveryEstimate;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "availability_status", nullable = false, length = 30)
    private ProductAvailabilityStatus availabilityStatus = ProductAvailabilityStatus.FAST_90M;

    @Builder.Default
    @Column(name = "prep_time_minutes", nullable = false)
    private Integer prepTimeMinutes = 45;

    @Builder.Default
    @Column(name = "daily_capacity", nullable = false)
    private Integer dailyCapacity = 20;

    @Builder.Default
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private java.util.List<ProductImage> images = new java.util.ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private java.util.List<ProductVariant> variants = new java.util.ArrayList<>();

    public enum ProductAvailabilityStatus {
        FAST_90M,         // Giao nhanh 90 phút
        PRE_ORDER_3H,     // Cần đặt trước
        OUT_OF_MATERIAL,  // Tạm hết nguyên liệu
        HIDDEN,           // Đang ẩn
        DISCONTINUED      // Ngừng kinh doanh
    }
    @ManyToMany
    @JoinTable(
            name = "product_categories",
            joinColumns = @JoinColumn(name = "product_id"),
            inverseJoinColumns = @JoinColumn(name = "category_id")
    )
    private Set<Category> categories = new HashSet<>();

    public enum DeliverySla { FAST_90M, PRE_ORDER_3H }
}