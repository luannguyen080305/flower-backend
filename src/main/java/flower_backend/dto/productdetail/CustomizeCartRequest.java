package flower_backend.dto.productdetail;

import lombok.*;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CustomizeCartRequest {
    private Long productId;
    private Long variantId;
    private Integer quantity;
    private List<Long> addonIds;
    private String greetingMessage;
    private String bannerText;
    private String privateNote;
    private Boolean anonymousGift;
    private Boolean requirePhotoApproval;
}