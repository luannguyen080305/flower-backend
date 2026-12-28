package flower_backend.dto;

import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderPrintDto {
    private Long orderId;
    private String orderCode;
    private String qrPayload;          // Chuỗi mã hóa QR tra cứu đơn hàng
    private String orderStatus;
    private String deliveryTypeLabel;  // "GIAO NHANH 90 PHÚT" hoặc "ĐẶT TRƯỚC / TIÊU CHUẨN"

    // Thông tin giao nhận (chỉ trả về cho nhân viên được phân quyền)
    private String receiverName;
    private String receiverPhone;
    private String shippingAddress;
    private LocalDateTime deliveryTime;

    // Thông tin người gửi (tự động che nếu isAnonymous = true)
    private boolean anonymous;
    private String senderDisplayName;
    private String senderDisplayPhone;

    // Nội dung thiệp & băng rôn
    private String cardMessage;
    private String bannerMessage;

    // Thu hộ COD cho shipper (0đ nếu đã thanh toán)
    private String paymentMethod;
    private String paymentStatus;
    private BigDecimal codAmountToCollect;

    // Danh sách sản phẩm hiển thị cho xưởng & shipper đối chiếu
    private List<PrintOrderItemDto> items;
    private LocalDateTime generatedAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PrintOrderItemDto {
        private String productName;
        private String variantName;
        private Integer quantity;
    }
}