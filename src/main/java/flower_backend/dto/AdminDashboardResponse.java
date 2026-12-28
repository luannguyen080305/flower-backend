package flower_backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminDashboardResponse {

    // 1. Doanh thu (xử lý thống nhất bằng BigDecimal tại Backend)
    private BigDecimal todayRevenue;
    private BigDecimal monthRevenue;
    private BigDecimal filteredRevenue;

    // 2. Thống kê số lượng đơn hàng theo kỳ lọc
    private long totalOrders;
    private long pendingOrders;      // Chờ xác nhận (PENDING)
    private long processingOrders;   // Đang xử lý / Cắm & Giao (CONFIRMED, PREPARING, DELIVERING)
    private long completedOrders;    // Hoàn thành (COMPLETED)
    private long cancelledOrders;    // Đã hủy (CANCELLED)

    // 3. Biểu đồ doanh thu theo ngày hoặc tháng
    private List<RevenuePoint> revenueChart;

    // 4. Biểu đồ phân bổ trạng thái đơn hàng
    private List<StatusPoint> statusDistribution;

    // 5. Top sản phẩm bán chạy
    private List<TopProductItem> topProducts;

    // 6. Cảnh báo vận hành
    private AlertSummary alerts;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RevenuePoint {
        private String label;        // VD: "23/11" hoặc "T11/2026"
        private String dateKey;      // VD: "2026-11-23"
        private BigDecimal revenue;
        private long orderCount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StatusPoint {
        private String status;
        private String label;
        private long count;
        private double percentage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TopProductItem {
        private Long productId;
        private String productName;
        private String imageUrl;
        private long soldQuantity;
        private BigDecimal revenue;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AlertSummary {
        private List<OrderAlertItem> lateRiskOrders;       // Đơn sắp trễ hoặc quá hạn giao
        private List<OrderAlertItem> unconfirmedPayments;  // Thanh toán chuyển khoản/QR chưa xác nhận
        private List<LowStockItem> lowStockMaterials;      // Nguyên liệu / hoa sắp hết
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderAlertItem {
        private Long orderId;
        private String orderCode;
        private String customerName;
        private String customerPhone;
        private BigDecimal totalAmount;
        private String status;
        private String paymentMethod;
        private String paymentStatus;
        private LocalDateTime deliveryTime;
        private String alertNote;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LowStockItem {
        private Long id;
        private String name;
        private String unit;
        private int currentStock;
        private int minThreshold;
    }
}