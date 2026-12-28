package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "product_addons")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductAddon {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "category_type", nullable = false, length = 50)
    private String categoryType;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal price;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(length = 255)
    private String description;

    @Column(nullable = false)
    private Integer stock = 50;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;
}