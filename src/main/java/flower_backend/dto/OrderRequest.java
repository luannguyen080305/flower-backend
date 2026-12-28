package flower_backend.dto;

import flower_backend.entity.Order;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class OrderRequest {
    private String senderName;
    private String senderPhone;
    private String receiverName;
    private String receiverPhone;
    private String shippingAddress;
    private BigDecimal shippingFee;
    private LocalDateTime deliveryTime;
    private Boolean isAnonymous;
    private String cardMessage;
    private String bannerMessage;
    private Boolean requirePhotoPreview;
    private String voucherCode;
    private Order.PaymentMethod paymentMethod;
    private List<CartItemDTO> items;

    @Data
    public static class CartItemDTO {
        private Long productId;
        private String variantName;
        private Integer quantity;
    }
}