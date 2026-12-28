package flower_backend.dto.cart;

import flower_backend.dto.productdetail.AddonItemDTO;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CartPreviewResponse {

    private List<VerifiedCartItemDTO> items;
    private int totalQuantity;

    // Các khoản tiền do Backend xác thực từ DB
    private BigDecimal subtotal;
    private BigDecimal discountAmount;
    private BigDecimal estimatedShippingFee;
    private BigDecimal finalTotal;

    // Thông tin Voucher & Giao hàng
    private String appliedVoucherCode;
    private boolean voucherValid;
    private String voucherMessage;
    private String shippingNote;
    private boolean hasStockIssue;

    // Danh sách mã ưu đãi đang mở để khách chọn nhanh
    private List<AvailableVoucherDTO> availableVouchers;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class VerifiedCartItemDTO {
        private String cartItemKey;
        private Long productId;
        private String sku;
        private String productName;
        private Long variantId;
        private String sizeName;
        private String imageUrl;

        private int quantity;
        private int availableStock;
        private boolean inStock;
        private String stockWarning;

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
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AvailableVoucherDTO {
        private String code;
        private String description;
        private BigDecimal minOrderAmount;
    }
}