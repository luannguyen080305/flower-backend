package flower_backend.dto.discovery;

import lombok.Builder;
import lombok.Data;
import java.math.BigDecimal;

@Data
@Builder
public class InstantSearchItemDTO {
    private Long id;
    private String sku;
    private String name;
    private String imageUrl;
    private BigDecimal price;
    private BigDecimal originalPrice;
    private String deliveryEstimate;
    private boolean inStock;
}