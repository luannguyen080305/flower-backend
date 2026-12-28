package flower_backend.service;

import flower_backend.dto.ReportDtos.*;
import flower_backend.entity.*;
import flower_backend.entity.ReportExportLog.ExportFormat;
import flower_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportService {

    private final OrderRepository orderRepository;
    private final PaymentTransactionRepository paymentTxRepository;
    private final ReportMaterialExpenseRepository expenseRepository;
    private final ReportExportLogRepository exportLogRepository;
    private final UserRepository userRepository;

    private static final BigDecimal VIP_SPEND_THRESHOLD = BigDecimal.valueOf(3_000_000);
    private static final int VIP_ORDER_THRESHOLD = 3;
    private static final BigDecimal DEFAULT_COGS_RATIO = BigDecimal.valueOf(0.40);

    // ==================== 1. TỔNG HỢP BÁO CÁO & SO SÁNH GIAI ĐOẠN ====================

    public ComprehensiveReportResponse buildReport(LocalDate startDate, LocalDate endDate, String groupBy) {
        LocalDate end = (endDate != null) ? endDate : LocalDate.now();
        LocalDate start = (startDate != null) ? startDate : end.minusDays(29);
        if (start.isAfter(end)) {
            LocalDate tmp = start;
            start = end;
            end = tmp;
        }
        String mode = "MONTHLY".equalsIgnoreCase(groupBy) ? "MONTHLY" : "DAILY";

        // Xác định giai đoạn liền kề trước đó có cùng độ dài ngày để so sánh
        long daysSpan = ChronoUnit.DAYS.between(start, end) + 1;
        LocalDate prevEnd = start.minusDays(1);
        LocalDate prevStart = prevEnd.minusDays(daysSpan - 1);

        List<Order> allOrders = orderRepository.findAll();
        List<PaymentTransaction> allTxs = paymentTxRepository.findAll();

        List<Order> currentOrders = filterOrdersByDate(allOrders, start, end);
        List<Order> prevOrders = filterOrdersByDate(allOrders, prevStart, prevEnd);

        List<PaymentTransaction> currentTxs = filterTxsByDate(allTxs, start, end);
        List<PaymentTransaction> prevTxs = filterTxsByDate(allTxs, prevStart, prevEnd);

        List<ReportMaterialExpense> currentExpenses =
                expenseRepository.findByExpenseDateBetweenOrderByExpenseDateDescIdDesc(start, end);
        List<ReportMaterialExpense> prevExpenses =
                expenseRepository.findByExpenseDateBetweenOrderByExpenseDateDescIdDesc(prevStart, prevEnd);

        // Tính chỉ số tài chính kỳ hiện tại & kỳ trước
        PeriodFinancialCalc curFin = calculateFinancials(currentOrders, currentTxs, currentExpenses);
        PeriodFinancialCalc prevFin = calculateFinancials(prevOrders, prevTxs, prevExpenses);

        OperationalSummaryDto curOps = calculateOperations(currentOrders);
        OperationalSummaryDto prevOps = calculateOperations(prevOrders);

        double profitMargin = curFin.netRevenue.compareTo(BigDecimal.ZERO) > 0
                ? curFin.netProfit.multiply(BigDecimal.valueOf(100))
                .divide(curFin.netRevenue, 1, RoundingMode.HALF_UP).doubleValue()
                : 0.0;

        FinancialSummaryDto financialDto = FinancialSummaryDto.builder()
                .grossRevenue(curFin.grossRevenue)
                .actualCollected(curFin.actualCollected)
                .netRevenue(curFin.netRevenue)
                .netProfit(curFin.netProfit)
                .profitMarginPercent(profitMargin)
                .materialCost(curFin.materialCost)
                .materialCostEstimated(curFin.materialCostEstimated)
                .shippingCost(curFin.shippingCost)
                .discountCost(curFin.discountCost)
                .refundCost(curFin.refundCost)
                .grossRevenueGrowthPct(calcGrowthPct(curFin.grossRevenue, prevFin.grossRevenue))
                .actualCollectedGrowthPct(calcGrowthPct(curFin.actualCollected, prevFin.actualCollected))
                .netRevenueGrowthPct(calcGrowthPct(curFin.netRevenue, prevFin.netRevenue))
                .netProfitGrowthPct(calcGrowthPct(curFin.netProfit, prevFin.netProfit))
                .successOrdersGrowthPct(calcGrowthPct(
                        BigDecimal.valueOf(curOps.getSuccessOrders()),
                        BigDecimal.valueOf(prevOps.getSuccessOrders())
                ))
                .build();

        // Chuỗi thời gian theo Ngày hoặc Tháng
        List<TimeSeriesPointDto> timeSeries = buildTimeSeries(start, end, mode, currentOrders, currentTxs, currentExpenses);

        // Top sản phẩm & Doanh thu theo danh mục
        ProductAndCategoryResult prodCat = buildProductAndCategoryStats(currentOrders);

        // Phân khúc khách hàng (Mới, Quay lại, VIP)
        CustomerSegmentSummaryDto customerSummary = buildCustomerSegments(allOrders, currentOrders, start);

        // Danh sách chi phí nguyên liệu
        List<MaterialExpenseDto> expenseDtos = currentExpenses.stream()
                .map(e -> MaterialExpenseDto.builder()
                        .id(e.getId())
                        .expenseDate(e.getExpenseDate())
                        .categoryName(e.getCategoryName())
                        .description(e.getDescription())
                        .amount(e.getAmount())
                        .createdBy(e.getCreatedBy())
                        .build())
                .toList();

        // Danh sách đơn hàng chi tiết trong kỳ để drill-down
        List<OrderDrilldownDto> drilldownOrders = currentOrders.stream()
                .sorted(Comparator.comparing(Order::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(o -> OrderDrilldownDto.builder()
                        .id(o.getId())
                        .orderCode(o.getOrderCode())
                        .customerName(o.getSenderName())
                        .customerPhone(o.getSenderPhone())
                        .status(o.getStatus() != null ? o.getStatus().name() : "PENDING")
                        .paymentStatus(o.getPaymentStatus() != null ? o.getPaymentStatus().name() : "UNPAID")
                        .totalAmount(nz(o.getTotalAmount()))
                        .shippingFee(nz(o.getShippingFee()))
                        .discountAmount(nz(o.getDiscountAmount()))
                        .finalAmount(nz(o.getFinalAmount()))
                        .createdAt(o.getCreatedAt())
                        .deliveryTime(o.getDeliveryTime())
                        .build())
                .toList();

        List<ExportLogRowDto> logs = exportLogRepository.findTop30ByOrderByCreatedAtDescIdDesc().stream()
                .map(l -> ExportLogRowDto.builder()
                        .id(l.getId())
                        .reportType(l.getReportType())
                        .exportFormat(l.getExportFormat().name())
                        .dateRange(l.getDateRange())
                        .performedBy(l.getPerformedBy())
                        .createdAt(l.getCreatedAt())
                        .build())
                .toList();

        return ComprehensiveReportResponse.builder()
                .startDate(start)
                .endDate(end)
                .prevStartDate(prevStart)
                .prevEndDate(prevEnd)
                .groupBy(mode)
                .financial(financialDto)
                .operations(curOps)
                .customers(customerSummary)
                .timeSeries(timeSeries)
                .topProducts(prodCat.topProducts)
                .categoryRevenues(prodCat.categoryRevenues)
                .materialExpenses(expenseDtos)
                .periodOrders(drilldownOrders)
                .exportLogs(logs)
                .build();
    }

    // ==================== 2. GHI NHẬN CHI PHÍ NGUYÊN LIỆU ====================

    @Transactional
    public MaterialExpenseDto addMaterialExpense(CreateMaterialExpenseRequest req) {
        if (req.getDescription() == null || req.getDescription().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập nội dung chi phí nguyên liệu.");
        }
        if (req.getAmount() == null || req.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số tiền chi phí phải lớn hơn 0.");
        }

        ReportMaterialExpense saved = expenseRepository.save(ReportMaterialExpense.builder()
                .expenseDate(req.getExpenseDate() != null ? req.getExpenseDate() : LocalDate.now())
                .categoryName(req.getCategoryName() != null && !req.getCategoryName().isBlank()
                        ? req.getCategoryName().trim() : "Hoa tươi & Lá phụ")
                .description(req.getDescription().trim())
                .amount(req.getAmount())
                .createdBy(getCurrentOperatorName())
                .createdAt(LocalDateTime.now())
                .build());

        return MaterialExpenseDto.builder()
                .id(saved.getId())
                .expenseDate(saved.getExpenseDate())
                .categoryName(saved.getCategoryName())
                .description(saved.getDescription())
                .amount(saved.getAmount())
                .createdBy(saved.getCreatedBy())
                .build();
    }

    @Transactional
    public void deleteMaterialExpense(Long id) {
        expenseRepository.deleteById(id);
    }

    // ==================== 3. XUẤT EXCEL (.XLSX CÓ ĐỊNH DẠNG) & PDF (1-CLICK) ====================

    @Transactional
    public byte[] exportExcelReport(LocalDate startDate, LocalDate endDate, String groupBy) {
        ComprehensiveReportResponse r = buildReport(startDate, endDate, groupBy);
        String operator = getCurrentOperatorName();
        recordAuditLog("BAO_CAO_TAI_CHINH_TONG_HOP", ExportFormat.EXCEL, r.getStartDate() + " -> " + r.getEndDate());
        return StyledExcelReportBuilder.build(r, operator);
    }

    @Transactional
    public byte[] exportPdfReport(LocalDate startDate, LocalDate endDate, String groupBy) {
        ComprehensiveReportResponse r = buildReport(startDate, endDate, groupBy);
        recordAuditLog("BAO_CAO_TAI_CHINH_TONG_HOP", ExportFormat.PDF, r.getStartDate() + " -> " + r.getEndDate());

        DateTimeFormatter dFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        List<String> lines = new ArrayList<>();
        lines.add("DO FLORIST - BAO CAO KINH DOANH & TAI CHINH");
        lines.add("Ky bao cao: " + r.getStartDate().format(dFmt) + " - " + r.getEndDate().format(dFmt));
        lines.add("Nguoi xuat bao cao: " + toAsciiSafe(getCurrentOperatorName()));
        lines.add("----------------------------------------------------------------------");
        lines.add("1. PHAN TACH TAI CHINH & LOI NHUAN");
        lines.add("   - Doanh thu gop (Gross Revenue):   " + formatVndPlain(r.getFinancial().getGrossRevenue()) + " (" + signedPct(r.getFinancial().getGrossRevenueGrowthPct()) + ")");
        lines.add("   - Tien thuc nhan (Actual Cash):    " + formatVndPlain(r.getFinancial().getActualCollected()) + " (" + signedPct(r.getFinancial().getActualCollectedGrowthPct()) + ")");
        lines.add("   - Doanh thu thuan (Net Revenue):   " + formatVndPlain(r.getFinancial().getNetRevenue()) + " (" + signedPct(r.getFinancial().getNetRevenueGrowthPct()) + ")");
        lines.add("   - Loi nhuan (Net Profit):          " + formatVndPlain(r.getFinancial().getNetProfit()) + " (Bien LN: " + r.getFinancial().getProfitMarginPercent() + "%)");
        lines.add("   - Chi phi nguyen lieu (COGS):      " + formatVndPlain(r.getFinancial().getMaterialCost()));
        lines.add("   - Phi giao hang:                   " + formatVndPlain(r.getFinancial().getShippingCost()));
        lines.add("   - Giam gia / Voucher:              " + formatVndPlain(r.getFinancial().getDiscountCost()));
        lines.add("   - Hoan tien (Refund):              " + formatVndPlain(r.getFinancial().getRefundCost()));
        lines.add("----------------------------------------------------------------------");
        lines.add("2. VAN HANH DON HANG & KHACH HANG");
        lines.add("   - Tong don: " + r.getOperations().getTotalOrders()
                + " | Thanh cong: " + r.getOperations().getSuccessOrders()
                + " | Huy: " + r.getOperations().getCancelledOrders());
        lines.add("   - Ty le hoan thanh dung gio: " + r.getOperations().getOnTimeDeliveryRatePercent() + "%");
        lines.add("   - Khach moi: " + r.getCustomers().getNewCustomers()
                + " | Quay lai: " + r.getCustomers().getReturningCustomers()
                + " | Khach VIP: " + r.getCustomers().getVipCustomers());
        lines.add("----------------------------------------------------------------------");
        lines.add("3. TOP SAN PHAM BAN CHAY");
        int rank = 1;
        for (TopProductRowDto p : r.getTopProducts().stream().limit(10).toList()) {
            lines.add("   #" + (rank++) + " " + toAsciiSafe(p.getProductName())
                    + " | SL: " + p.getQuantitySold()
                    + " | DT: " + formatVndPlain(p.getGrossRevenue()));
        }
        lines.add("----------------------------------------------------------------------");
        lines.add("4. DOANH THU THEO DANH MUC");
        for (CategoryRevenueRowDto c : r.getCategoryRevenues()) {
            lines.add("   - " + toAsciiSafe(c.getCategoryName())
                    + ": " + formatVndPlain(c.getGrossRevenue())
                    + " (" + c.getRevenueSharePercent() + "%)");
        }

        return generateSimplePdfBytes(lines);
    }

    // ==================== CORE FINANCIAL & OPERATIONAL CALCULATIONS ====================

    private static class PeriodFinancialCalc {
        BigDecimal grossRevenue = BigDecimal.ZERO;
        BigDecimal actualCollected = BigDecimal.ZERO;
        BigDecimal netRevenue = BigDecimal.ZERO;
        BigDecimal netProfit = BigDecimal.ZERO;
        BigDecimal materialCost = BigDecimal.ZERO;
        boolean materialCostEstimated = false;
        BigDecimal shippingCost = BigDecimal.ZERO;
        BigDecimal discountCost = BigDecimal.ZERO;
        BigDecimal refundCost = BigDecimal.ZERO;
    }

    private PeriodFinancialCalc calculateFinancials(
            List<Order> orders,
            List<PaymentTransaction> txs,
            List<ReportMaterialExpense> expenses
    ) {
        PeriodFinancialCalc calc = new PeriodFinancialCalc();

        List<Order> nonCancelled = orders.stream()
                .filter(o -> !isCancelled(o))
                .toList();

        for (Order o : nonCancelled) {
            BigDecimal goods = nz(o.getTotalAmount());
            BigDecimal ship = nz(o.getShippingFee());
            BigDecimal disc = nz(o.getDiscountAmount());

            calc.grossRevenue = calc.grossRevenue.add(goods).add(ship);
            calc.shippingCost = calc.shippingCost.add(ship);
            calc.discountCost = calc.discountCost.add(disc);
        }

        // Tiền thực nhận & Hoàn tiền từ bảng payment_transactions (hoặc đơn PAID nếu chưa có tx)
        Set<String> txOrderCodes = new HashSet<>();
        for (PaymentTransaction tx : txs) {
            if (tx.getOrderCode() != null) txOrderCodes.add(tx.getOrderCode());
            String st = tx.getStatus() != null ? tx.getStatus().name() : "";
            if ("SUCCESS".equals(st)) {
                calc.actualCollected = calc.actualCollected.add(nz(tx.getPaidAmount()));
            } else if ("REFUNDED".equals(st)) {
                BigDecimal ref = nz(tx.getRefundedAmount()).compareTo(BigDecimal.ZERO) > 0
                        ? nz(tx.getRefundedAmount()) : nz(tx.getPaidAmount());
                calc.refundCost = calc.refundCost.add(ref);
            }
        }
        // Bổ sung đơn đã đánh dấu PAID nhưng chưa có record trong payment_transactions
        for (Order o : nonCancelled) {
            if (!txOrderCodes.contains(o.getOrderCode()) && isPaid(o)) {
                calc.actualCollected = calc.actualCollected.add(nz(o.getFinalAmount()));
            }
        }

        // Doanh thu thuần = Doanh thu gộp - Giảm giá - Hoàn tiền
        calc.netRevenue = calc.grossRevenue
                .subtract(calc.discountCost)
                .subtract(calc.refundCost)
                .max(BigDecimal.ZERO);

        // Chi phí nguyên liệu (COGS)
        BigDecimal loggedMaterial = expenses.stream()
                .map(e -> nz(e.getAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (loggedMaterial.compareTo(BigDecimal.ZERO) > 0) {
            calc.materialCost = loggedMaterial;
            calc.materialCostEstimated = false;
        } else {
            // Ước tính định mức 40% tiền hàng khi chưa nhập phiếu chi nguyên liệu
            BigDecimal goodsOnly = nonCancelled.stream()
                    .map(o -> nz(o.getTotalAmount()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            calc.materialCost = goodsOnly.multiply(DEFAULT_COGS_RATIO).setScale(0, RoundingMode.HALF_UP);
            calc.materialCostEstimated = true;
        }

        // Lợi nhuận = Doanh thu thuần - Chi phí nguyên liệu - Phí giao hàng
        calc.netProfit = calc.netRevenue
                .subtract(calc.materialCost)
                .subtract(calc.shippingCost);

        return calc;
    }

    private OperationalSummaryDto calculateOperations(List<Order> orders) {
        int total = orders.size();
        int cancelled = (int) orders.stream().filter(this::isCancelled).count();
        int success = (int) orders.stream().filter(this::isSuccessOrder).count();
        int inProgress = Math.max(0, total - cancelled - success);

        double cancelRate = total > 0 ? round1((cancelled * 100.0) / total) : 0.0;

        // Tỷ lệ hoàn thành đúng giờ: tính trên các đơn thành công có cam kết deliveryTime
        List<Order> completedWithDue = orders.stream()
                .filter(this::isSuccessOrder)
                .filter(o -> o.getDeliveryTime() != null)
                .toList();

        double onTimeRate;
        if (completedWithDue.isEmpty()) {
            onTimeRate = success > 0 ? 100.0 : 0.0;
        } else {
            long onTimeCount = completedWithDue.stream()
                    .filter(o -> o.getCreatedAt() == null || !o.getDeliveryTime().isBefore(o.getCreatedAt()))
                    .count();
            onTimeRate = round1((onTimeCount * 100.0) / completedWithDue.size());
        }

        return OperationalSummaryDto.builder()
                .totalOrders(total)
                .successOrders(success)
                .cancelledOrders(cancelled)
                .inProgressOrders(inProgress)
                .cancellationRatePercent(cancelRate)
                .onTimeDeliveryRatePercent(onTimeRate)
                .build();
    }

    private List<TimeSeriesPointDto> buildTimeSeries(
            LocalDate start,
            LocalDate end,
            String mode,
            List<Order> orders,
            List<PaymentTransaction> txs,
            List<ReportMaterialExpense> expenses
    ) {
        DateTimeFormatter dayKeyFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        DateTimeFormatter dayLblFmt = DateTimeFormatter.ofPattern("dd/MM");
        DateTimeFormatter monthKeyFmt = DateTimeFormatter.ofPattern("yyyy-MM");
        DateTimeFormatter monthLblFmt = DateTimeFormatter.ofPattern("MM/yyyy");

        Map<String, String> buckets = new LinkedHashMap<>();
        if ("MONTHLY".equals(mode)) {
            YearMonth cur = YearMonth.from(start);
            YearMonth last = YearMonth.from(end);
            while (!cur.isAfter(last)) {
                buckets.put(cur.format(monthKeyFmt), "Tháng " + cur.format(monthLblFmt));
                cur = cur.plusMonths(1);
            }
        } else {
            LocalDate cur = start;
            while (!cur.isAfter(end)) {
                buckets.put(cur.format(dayKeyFmt), cur.format(dayLblFmt));
                cur = cur.plusDays(1);
            }
        }

        List<TimeSeriesPointDto> result = new ArrayList<>();
        for (Map.Entry<String, String> entry : buckets.entrySet()) {
            String key = entry.getKey();

            List<Order> bOrders = orders.stream()
                    .filter(o -> o.getCreatedAt() != null && toBucketKey(o.getCreatedAt().toLocalDate(), mode).equals(key))
                    .toList();
            List<PaymentTransaction> bTxs = txs.stream()
                    .filter(t -> {
                        LocalDateTime dt = t.getPaidAt() != null ? t.getPaidAt() : t.getCreatedAt();
                        return dt != null && toBucketKey(dt.toLocalDate(), mode).equals(key);
                    })
                    .toList();
            List<ReportMaterialExpense> bExps = expenses.stream()
                    .filter(e -> e.getExpenseDate() != null && toBucketKey(e.getExpenseDate(), mode).equals(key))
                    .toList();

            PeriodFinancialCalc fin = calculateFinancials(bOrders, bTxs, bExps);
            int cancelled = (int) bOrders.stream().filter(this::isCancelled).count();
            int success = (int) bOrders.stream().filter(this::isSuccessOrder).count();

            result.add(TimeSeriesPointDto.builder()
                    .periodKey(key)
                    .label(entry.getValue())
                    .totalOrders(bOrders.size())
                    .successOrders(success)
                    .cancelledOrders(cancelled)
                    .grossRevenue(fin.grossRevenue)
                    .actualCollected(fin.actualCollected)
                    .netRevenue(fin.netRevenue)
                    .netProfit(fin.netProfit)
                    .build());
        }
        return result;
    }

    private static class ProductAndCategoryResult {
        List<TopProductRowDto> topProducts = new ArrayList<>();
        List<CategoryRevenueRowDto> categoryRevenues = new ArrayList<>();
    }

    private ProductAndCategoryResult buildProductAndCategoryStats(List<Order> currentOrders) {
        ProductAndCategoryResult res = new ProductAndCategoryResult();

        Map<String, TopProductRowDto> prodMap = new LinkedHashMap<>();
        Map<String, CategoryRevenueRowDto> catMap = new LinkedHashMap<>();
        BigDecimal totalGoodsRevenue = BigDecimal.ZERO;

        for (Order o : currentOrders) {
            if (isCancelled(o) || o.getItems() == null) continue;
            Set<String> seenProdsInOrder = new HashSet<>();
            Set<String> seenCatsInOrder = new HashSet<>();

            for (OrderItem item : o.getItems()) {
                Product p = item.getProduct();
                String pKey = (p != null && p.getId() != null) ? "P-" + p.getId() : "P-UNKNOWN";
                String pName = (p != null && p.getName() != null) ? p.getName() : "Sản phẩm hoa tươi";
                String cName = extractCategoryName(p);

                int qty = item.getQuantity() != null ? item.getQuantity() : 0;
                BigDecimal lineRev = nz(item.getPriceAtPurchase()).multiply(BigDecimal.valueOf(qty));
                totalGoodsRevenue = totalGoodsRevenue.add(lineRev);

                TopProductRowDto pRow = prodMap.computeIfAbsent(pKey, k -> TopProductRowDto.builder()
                        .productId(p != null ? p.getId() : null)
                        .productName(pName)
                        .categoryName(cName)
                        .quantitySold(0)
                        .orderCount(0)
                        .grossRevenue(BigDecimal.ZERO)
                        .build());
                pRow.setQuantitySold(pRow.getQuantitySold() + qty);
                pRow.setGrossRevenue(pRow.getGrossRevenue().add(lineRev));
                if (seenProdsInOrder.add(pKey)) {
                    pRow.setOrderCount(pRow.getOrderCount() + 1);
                }

                CategoryRevenueRowDto cRow = catMap.computeIfAbsent(cName, k -> CategoryRevenueRowDto.builder()
                        .categoryName(cName)
                        .quantitySold(0)
                        .orderCount(0)
                        .grossRevenue(BigDecimal.ZERO)
                        .build());
                cRow.setQuantitySold(cRow.getQuantitySold() + qty);
                cRow.setGrossRevenue(cRow.getGrossRevenue().add(lineRev));
                if (seenCatsInOrder.add(cName)) {
                    cRow.setOrderCount(cRow.getOrderCount() + 1);
                }
            }
        }

        final BigDecimal denom = totalGoodsRevenue;
        res.topProducts = prodMap.values().stream()
                .peek(r -> r.setRevenueSharePercent(denom.compareTo(BigDecimal.ZERO) > 0
                        ? round1(r.getGrossRevenue().doubleValue() * 100.0 / denom.doubleValue()) : 0.0))
                .sorted(Comparator.comparing(TopProductRowDto::getGrossRevenue).reversed())
                .limit(10)
                .toList();

        res.categoryRevenues = catMap.values().stream()
                .peek(r -> r.setRevenueSharePercent(denom.compareTo(BigDecimal.ZERO) > 0
                        ? round1(r.getGrossRevenue().doubleValue() * 100.0 / denom.doubleValue()) : 0.0))
                .sorted(Comparator.comparing(CategoryRevenueRowDto::getGrossRevenue).reversed())
                .toList();

        return res;
    }

    private CustomerSegmentSummaryDto buildCustomerSegments(
            List<Order> allOrders,
            List<Order> currentOrders,
            LocalDate periodStart
    ) {
        // Thống kê lịch sử tích lũy toàn thời gian theo số điện thoại người đặt
        Map<String, List<Order>> lifetimeByPhone = allOrders.stream()
                .filter(o -> !isCancelled(o) && o.getSenderPhone() != null && !o.getSenderPhone().isBlank())
                .collect(Collectors.groupingBy(o -> o.getSenderPhone().trim()));

        Map<String, List<Order>> periodByPhone = currentOrders.stream()
                .filter(o -> !isCancelled(o) && o.getSenderPhone() != null && !o.getSenderPhone().isBlank())
                .collect(Collectors.groupingBy(o -> o.getSenderPhone().trim()));

        int newCount = 0;
        int returningCount = 0;
        int vipCount = 0;
        List<CustomerMetricRow> rows = new ArrayList<>();

        for (Map.Entry<String, List<Order>> entry : periodByPhone.entrySet()) {
            String phone = entry.getKey();
            List<Order> pOrders = entry.getValue();
            List<Order> lOrders = lifetimeByPhone.getOrDefault(phone, pOrders);

            BigDecimal periodSpent = pOrders.stream().map(o -> nz(o.getFinalAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal lifetimeSpent = lOrders.stream().map(o -> nz(o.getFinalAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);

            LocalDateTime firstOrderTime = lOrders.stream()
                    .map(Order::getCreatedAt)
                    .filter(Objects::nonNull)
                    .min(LocalDateTime::compareTo)
                    .orElse(LocalDateTime.now());

            boolean isVip = lifetimeSpent.compareTo(VIP_SPEND_THRESHOLD) >= 0 || lOrders.size() >= VIP_ORDER_THRESHOLD;
            boolean isNew = !firstOrderTime.toLocalDate().isBefore(periodStart) && lOrders.size() == 1;

            String segment;
            if (isVip) {
                segment = "VIP";
                vipCount++;
            } else if (isNew) {
                segment = "NEW";
                newCount++;
            } else {
                segment = "RETURNING";
                returningCount++;
            }

            String name = pOrders.get(0).getSenderName() != null ? pOrders.get(0).getSenderName() : "Khách hàng";
            rows.add(CustomerMetricRow.builder()
                    .customerName(name)
                    .customerPhone(phone)
                    .segment(segment)
                    .orderCountInPeriod(pOrders.size())
                    .lifetimeOrders(lOrders.size())
                    .totalSpentInPeriod(periodSpent)
                    .lifetimeSpent(lifetimeSpent)
                    .build());
        }

        rows.sort(Comparator.comparing(CustomerMetricRow::getTotalSpentInPeriod).reversed());

        return CustomerSegmentSummaryDto.builder()
                .totalActiveCustomers(periodByPhone.size())
                .newCustomers(newCount)
                .returningCustomers(returningCount)
                .vipCustomers(vipCount)
                .topCustomers(rows.stream().limit(10).toList())
                .build();
    }

    // ==================== HELPERS & PURE JAVA PDF GENERATOR ====================

    private List<Order> filterOrdersByDate(List<Order> orders, LocalDate start, LocalDate end) {
        LocalDateTime from = start.atStartOfDay();
        LocalDateTime to = end.atTime(LocalTime.MAX);
        return orders.stream()
                .filter(o -> o.getCreatedAt() != null && !o.getCreatedAt().isBefore(from) && !o.getCreatedAt().isAfter(to))
                .toList();
    }

    private List<PaymentTransaction> filterTxsByDate(List<PaymentTransaction> txs, LocalDate start, LocalDate end) {
        LocalDateTime from = start.atStartOfDay();
        LocalDateTime to = end.atTime(LocalTime.MAX);
        return txs.stream()
                .filter(t -> {
                    LocalDateTime dt = t.getPaidAt() != null ? t.getPaidAt() : t.getCreatedAt();
                    return dt != null && !dt.isBefore(from) && !dt.isAfter(to);
                })
                .toList();
    }

    private boolean isCancelled(Order o) {
        return o.getStatus() != null && "CANCELLED".equalsIgnoreCase(o.getStatus().name());
    }

    private boolean isSuccessOrder(Order o) {
        if (o.getStatus() == null) return false;
        String st = o.getStatus().name().toUpperCase();
        return st.equals("COMPLETED") || st.equals("DELIVERED") || isPaid(o);
    }

    private boolean isPaid(Order o) {
        return o.getPaymentStatus() != null && "PAID".equalsIgnoreCase(o.getPaymentStatus().name());
    }

    private String toBucketKey(LocalDate date, String mode) {
        return "MONTHLY".equals(mode)
                ? date.format(DateTimeFormatter.ofPattern("yyyy-MM"))
                : date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
    }

    private String extractCategoryName(Product p) {
        if (p == null) return "Hoa thiết kế";
        try {
            Method m = p.getClass().getMethod("getCategory");
            Object cat = m.invoke(p);
            if (cat != null) {
                Method nameM = cat.getClass().getMethod("getName");
                Object name = nameM.invoke(cat);
                if (name != null) return String.valueOf(name);
            }
        } catch (Exception ignored) {
        }
        return "Hoa thiết kế";
    }

    private double calcGrowthPct(BigDecimal current, BigDecimal previous) {
        if (previous == null || previous.compareTo(BigDecimal.ZERO) == 0) {
            return (current != null && current.compareTo(BigDecimal.ZERO) > 0) ? 100.0 : 0.0;
        }
        double cur = current != null ? current.doubleValue() : 0.0;
        double prev = previous.doubleValue();
        return round1(((cur - prev) / Math.abs(prev)) * 100.0);
    }

    private double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }

    private BigDecimal nz(BigDecimal val) {
        return val != null ? val : BigDecimal.ZERO;
    }

    private String signedPct(double pct) {
        return (pct >= 0 ? "+" : "") + pct + "%";
    }

    private String formatVndPlain(BigDecimal val) {
        return String.format("%,d VND", nz(val).longValue());
    }

    private String toAsciiSafe(String input) {
        if (input == null) return "";
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');
        return normalized.replaceAll("[^\\x20-\\x7E]", "");
    }

    private byte[] generateSimplePdfBytes(List<String> lines) {
        StringBuilder stream = new StringBuilder("BT\n/F1 10 Tf\n45 795 Td\n14 TL\n");
        for (String line : lines) {
            String safe = toAsciiSafe(line).replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
            stream.append("(").append(safe).append(") Tj\nT*\n");
        }
        stream.append("ET\n");
        byte[] streamBytes = stream.toString().getBytes(StandardCharsets.US_ASCII);

        List<String> objects = List.of(
                "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
                "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n",
                "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >> endobj\n",
                "4 0 obj << /Length " + streamBytes.length + " >> stream\n" + stream + "endstream\nendobj\n",
                "5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Courier >> endobj\n"
        );

        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        for (String obj : objects) {
            offsets.add(pdf.length());
            pdf.append(obj);
        }
        int xrefOffset = pdf.length();
        pdf.append("xref\n0 ").append(objects.size() + 1).append("\n");
        pdf.append("0000000000 65535 f \n");
        for (int off : offsets) {
            pdf.append(String.format("%010d 00000 n \n", off));
        }
        pdf.append("trailer << /Size ").append(objects.size() + 1).append(" /Root 1 0 R >>\n");
        pdf.append("startxref\n").append(xrefOffset).append("\n%%EOF");
        return pdf.toString().getBytes(StandardCharsets.US_ASCII);
    }

    private void recordAuditLog(String reportType, ExportFormat format, String range) {
        exportLogRepository.save(ReportExportLog.builder()
                .reportType(reportType)
                .exportFormat(format)
                .dateRange(range)
                .performedBy(getCurrentOperatorName())
                .createdAt(LocalDateTime.now())
                .build());
    }

    private String getCurrentOperatorName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return "Quản trị viên";
        if (auth.getPrincipal() instanceof User u) return u.getFullName();
        return userRepository.findByEmail(auth.getName()).map(User::getFullName).orElse("Quản trị viên");
    }
}