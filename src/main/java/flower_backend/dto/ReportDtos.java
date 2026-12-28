package flower_backend.dto;

import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class ReportDtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class FinancialSummaryDto {
        // 4 chỉ số tài chính tách bạch rõ ràng
        private BigDecimal grossRevenue;        // Doanh thu gộp (Tiền hàng + Phí ship trước giảm giá)
        private BigDecimal actualCollected;     // Tiền thực nhận (Từ giao dịch SUCCESS đã trừ hoàn tiền)
        private BigDecimal netRevenue;          // Doanh thu thuần (Doanh thu gộp - Giảm giá - Hoàn tiền)
        private BigDecimal netProfit;           // Lợi nhuận (Doanh thu thuần - Chi phí nguyên liệu - Phí giao)
        private double profitMarginPercent;     // Biên lợi nhuận (%)

        // Bóc tách chi phí & khấu trừ
        private BigDecimal materialCost;        // Chi phí nguyên liệu (COGS)
        private boolean materialCostEstimated;  // true nếu chưa có phiếu chi nguyên liệu (tính ước tính 40%)
        private BigDecimal shippingCost;        // Phí giao hàng
        private BigDecimal discountCost;        // Giảm giá / Voucher
        private BigDecimal refundCost;          // Hoàn tiền

        // Chỉ số tăng trưởng so với giai đoạn trước (%)
        private double grossRevenueGrowthPct;
        private double actualCollectedGrowthPct;
        private double netRevenueGrowthPct;
        private double netProfitGrowthPct;
        private double successOrdersGrowthPct;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class OperationalSummaryDto {
        private int totalOrders;
        private int successOrders;
        private int cancelledOrders;
        private int inProgressOrders;
        private double cancellationRatePercent;
        private double onTimeDeliveryRatePercent; // Tỷ lệ hoàn thành đúng giờ (%)
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CustomerSegmentSummaryDto {
        private int totalActiveCustomers;
        private int newCustomers;         // Khách mới mua lần đầu trong kỳ
        private int returningCustomers;   // Khách quay lại
        private int vipCustomers;         // Khách VIP (tích lũy >= 3.000.000đ hoặc >= 3 đơn thành công)
        private List<CustomerMetricRow> topCustomers;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CustomerMetricRow {
        private String customerName;
        private String customerPhone;
        private String segment; // NEW | RETURNING | VIP
        private int orderCountInPeriod;
        private int lifetimeOrders;
        private BigDecimal totalSpentInPeriod;
        private BigDecimal lifetimeSpent;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class TimeSeriesPointDto {
        private String periodKey;       // yyyy-MM-dd hoặc yyyy-MM
        private String label;           // dd/MM hoặc MM/yyyy
        private int totalOrders;
        private int successOrders;
        private int cancelledOrders;
        private BigDecimal grossRevenue;
        private BigDecimal actualCollected;
        private BigDecimal netRevenue;
        private BigDecimal netProfit;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class TopProductRowDto {
        private Long productId;
        private String productName;
        private String categoryName;
        private int quantitySold;
        private int orderCount;
        private BigDecimal grossRevenue;
        private double revenueSharePercent;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CategoryRevenueRowDto {
        private String categoryName;
        private int quantitySold;
        private int orderCount;
        private BigDecimal grossRevenue;
        private double revenueSharePercent;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class MaterialExpenseDto {
        private Long id;
        private LocalDate expenseDate;
        private String categoryName;
        private String description;
        private BigDecimal amount;
        private String createdBy;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CreateMaterialExpenseRequest {
        private LocalDate expenseDate;
        private String categoryName;
        private String description;
        private BigDecimal amount;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class OrderDrilldownDto {
        private Long id;
        private String orderCode;
        private String customerName;
        private String customerPhone;
        private String status;
        private String paymentStatus;
        private BigDecimal totalAmount;
        private BigDecimal shippingFee;
        private BigDecimal discountAmount;
        private BigDecimal finalAmount;
        private LocalDateTime createdAt;
        private LocalDateTime deliveryTime;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ExportLogRowDto {
        private Long id;
        private String reportType;
        private String exportFormat;
        private String dateRange;
        private String performedBy;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ComprehensiveReportResponse {
        private LocalDate startDate;
        private LocalDate endDate;
        private LocalDate prevStartDate;
        private LocalDate prevEndDate;
        private String groupBy; // DAILY | MONTHLY
        private FinancialSummaryDto financial;
        private OperationalSummaryDto operations;
        private CustomerSegmentSummaryDto customers;
        private List<TimeSeriesPointDto> timeSeries;
        private List<TopProductRowDto> topProducts;
        private List<CategoryRevenueRowDto> categoryRevenues;
        private List<MaterialExpenseDto> materialExpenses;
        private List<OrderDrilldownDto> periodOrders;
        private List<ExportLogRowDto> exportLogs;
    }
}