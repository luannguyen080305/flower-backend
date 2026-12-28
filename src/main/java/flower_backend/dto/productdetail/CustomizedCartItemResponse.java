package flower_backend.dto.productdetail;

import lombok.*;
import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomizedCartItemResponse {
    private String cartItemKey;
    private Long productId;
    private String sku;
    private String productName;
    private Long variantId;
    private String sizeName;
    private String imageUrl;
    private int quantity;
    private BigDecimal flowerUnitPrice;
    private BigDecimal addonsUnitPrice;
    private BigDecimal unitTotalPrice;
    private BigDecimal lineTotalPrice;
    private List<AddonItemDTO> selectedAddons;
    private String greetingMessage;
    private String bannerText;
    private String privateNote;
    private boolean anonymousGift;
    private boolean requirePhotoApproval;
    private int prepTimeMinutes;
    private String deliveryEstimate;
}