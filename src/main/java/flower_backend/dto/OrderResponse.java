package flower_backend.dto;

import flower_backend.entity.Order;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class OrderResponse {
    private Order order;
    private String vietQrUrl; // Link ảnh QR động tự điền số tiền & nội dung chuyển khoản
}