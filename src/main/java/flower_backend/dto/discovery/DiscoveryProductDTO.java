package flower_backend.dto.discovery;

import lombok.Builder;
import lombok.Data;
import java.math.BigDecimal;

@Data
@Builder
public class DiscoveryProductDTO {
    private Long id;
    private String sku;
    private String name;
    private String imageUrl;
    private BigDecimal price;          // Giá bán thực tế (lấy từ server)
    private BigDecimal originalPrice;  // Giá gốc (nếu đang khuyến mãi)
    private Integer discountPercent;
    private String badge;              // "Bán chạy", "Mới", "Ưu đãi"
    private String deliveryEstimate;   // "Giao hỏa tốc 90p", "Giao trong 2 giờ"...
    private String occasionSlug;
    private String occasionName;
    private String style;
    private String flowerType;
    private String colorTone;
    private boolean inStock;
    private int stockQuantity;
}