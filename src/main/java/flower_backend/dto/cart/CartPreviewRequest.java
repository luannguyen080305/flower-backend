package flower_backend.dto.cart;

import lombok.*;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CartPreviewRequest {

    private List<CartItemInput> items;
    private String voucherCode;
    private String district; // Quận/huyện giao tại Đà Nẵng để ước tính phí ship

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CartItemInput {
        private String cartItemKey;
        private Long productId;
        private Long variantId;
        private List<Long> addonIds;
        private Integer quantity;
        private String greetingMessage;
        private String bannerText;
        private String privateNote;
        private Boolean anonymousGift;
        private Boolean requirePhotoApproval;
    }
}