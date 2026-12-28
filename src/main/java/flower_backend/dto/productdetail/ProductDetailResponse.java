package flower_backend.dto.productdetail;

import lombok.*;
import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductDetailResponse {
    private Long id;
    private String sku;
    private String name;
    private String description;
    private String mainImageUrl;
    private List<String> albumImages;
    private BigDecimal basePrice;
    private BigDecimal originalBasePrice;
    private Integer discountPercent;
    private String badge;
    private String occasionName;
    private String style;
    private String flowerType;
    private String colorTone;
    private String deliveryEstimate;
    private int prepTimeMinutes;
    private int stockQuantity;
    private int maxOrderQuantity;
    private boolean acceptingOrders;
    private String orderStatusText;
    private List<SizeVariantDTO> variants;
    private List<AddonItemDTO> addons;
    private List<GreetingTemplateDTO> greetingTemplates;
}