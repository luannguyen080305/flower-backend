package flower_backend.service;

import flower_backend.dto.AdminDashboardResponse;
import flower_backend.dto.AdminDashboardResponse.*;
import flower_backend.entity.Order;
import flower_backend.repository.OrderRepository;
import flower_backend.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminDashboardService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;

    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("MM/yyyy");

    public AdminDashboardResponse getDashboardMetrics(LocalDate startDate, LocalDate endDate, String groupBy) {
        LocalDate today = LocalDate.now();
        LocalDate effectiveStart = (startDate != null) ? startDate : today.withDayOfMonth(1);
        LocalDate effectiveEnd = (endDate != null) ? endDate : today;
        String mode = "MONTH".equalsIgnoreCase(groupBy) ? "MONTH" : "DAY";

        List<Order> allOrders = orderRepository.findAll();

        // 1. Doanh thu hôm nay & trong tháng hiện tại (xử lý thống nhất trên final_amount)
        BigDecimal todayRevenue = calculateRevenue(
                filterOrdersByDateRange(allOrders, today, today)
        );
        BigDecimal monthRevenue = calculateRevenue(
                filterOrdersByDateRange(allOrders, today.withDayOfMonth(1), today)
        );

        // 2. Lọc đơn hàng theo khoảng thời gian Admin chọn
        List<Order> filteredOrders = filterOrdersByDateRange(allOrders, effectiveStart, effectiveEnd);
        BigDecimal filteredRevenue = calculateRevenue(filteredOrders);

        long totalOrders = filteredOrders.size();
        long pendingOrders = countByStatuses(filteredOrders, Set.of("PENDING"));
        long processingOrders = countByStatuses(filteredOrders, Set.of("PREPARING", "WAITING_APPROVAL", "DELIVERING"));
        long completedOrders = countByStatuses(filteredOrders, Set.of("COMPLETED"));
        long cancelledOrders = countByStatuses(filteredOrders, Set.of("CANCELLED"));

        // 3. Biểu đồ doanh thu theo ngày / tháng
        List<RevenuePoint> revenueChart = buildRevenueChart(filteredOrders, effectiveStart, effectiveEnd, mode);

        // 4. Biểu đồ tỷ trọng trạng thái đơn hàng
        List<StatusPoint> statusDistribution = buildStatusDistribution(
                totalOrders, pendingOrders, processingOrders, completedOrders, cancelledOrders
        );

        // 5. Top 5 sản phẩm bán chạy trong kỳ lọc
        List<TopProductItem> topProducts = buildTopProducts(filteredOrders, 5);

        // 6. Cảnh báo vận hành thời gian thực
        AlertSummary alerts = buildOperationalAlerts(allOrders);

        return AdminDashboardResponse.builder()
                .todayRevenue(todayRevenue)
                .monthRevenue(monthRevenue)
                .filteredRevenue(filteredRevenue)
                .totalOrders(totalOrders)
                .pendingOrders(pendingOrders)
                .processingOrders(processingOrders)
                .completedOrders(completedOrders)
                .cancelledOrders(cancelledOrders)
                .revenueChart(revenueChart)
                .statusDistribution(statusDistribution)
                .topProducts(topProducts)
                .alerts(alerts)
                .build();
    }

    private BigDecimal calculateRevenue(List<Order> orders) {
        return orders.stream()
                .filter(o -> !"CANCELLED".equalsIgnoreCase(getOrderStatus(o)))
                .map(this::getOrderFinalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<Order> filterOrdersByDateRange(List<Order> orders, LocalDate start, LocalDate end) {
        LocalDateTime from = start.atStartOfDay();
        LocalDateTime to = end.atTime(LocalTime.MAX);
        return orders.stream()
                .filter(o -> {
                    LocalDateTime created = getOrderCreatedAt(o);
                    return created != null && !created.isBefore(from) && !created.isAfter(to);
                })
                .toList();
    }

    private long countByStatuses(List<Order> orders, Set<String> targetStatuses) {
        return orders.stream()
                .filter(o -> targetStatuses.contains(getOrderStatus(o).toUpperCase()))
                .count();
    }

    private List<RevenuePoint> buildRevenueChart(List<Order> orders, LocalDate start, LocalDate end, String mode) {
        List<RevenuePoint> points = new ArrayList<>();

        if ("MONTH".equals(mode)) {
            YearMonth ymStart = YearMonth.from(start);
            YearMonth ymEnd = YearMonth.from(end);
            YearMonth cursor = ymStart;
            while (!cursor.isAfter(ymEnd)) {
                YearMonth currentYm = cursor;
                List<Order> bucket = orders.stream()
                        .filter(o -> {
                            LocalDateTime created = getOrderCreatedAt(o);
                            return created != null && YearMonth.from(created).equals(currentYm);
                        })
                        .toList();
                points.add(RevenuePoint.builder()
                        .label("T" + currentYm.format(MONTH_FMT))
                        .dateKey(currentYm.toString())
                        .revenue(calculateRevenue(bucket))
                        .orderCount(bucket.size())
                        .build());
                cursor = cursor.plusMonths(1);
            }
        } else {
            LocalDate cursor = start;
            while (!cursor.isAfter(end)) {
                LocalDate currentDay = cursor;
                List<Order> bucket = orders.stream()
                        .filter(o -> {
                            LocalDateTime created = getOrderCreatedAt(o);
                            return created != null && created.toLocalDate().equals(currentDay);
                        })
                        .toList();
                points.add(RevenuePoint.builder()
                        .label(currentDay.format(DAY_FMT))
                        .dateKey(currentDay.toString())
                        .revenue(calculateRevenue(bucket))
                        .orderCount(bucket.size())
                        .build());
                cursor = cursor.plusDays(1);
            }
        }
        return points;
    }

    private List<StatusPoint> buildStatusDistribution(long total, long pending, long processing, long completed, long cancelled) {
        return List.of(
                createStatusPoint("PENDING", "Chờ xác nhận", pending, total),
                createStatusPoint("PROCESSING", "Đang xử lý & Giao", processing, total),
                createStatusPoint("COMPLETED", "Hoàn thành", completed, total),
                createStatusPoint("CANCELLED", "Đã hủy", cancelled, total)
        );
    }

    private StatusPoint createStatusPoint(String status, String label, long count, long total) {
        double pct = total == 0 ? 0.0 : BigDecimal.valueOf(count * 100.0 / total)
                .setScale(1, RoundingMode.HALF_UP)
                .doubleValue();
        return StatusPoint.builder()
                .status(status)
                .label(label)
                .count(count)
                .percentage(pct)
                .build();
    }

    private List<TopProductItem> buildTopProducts(List<Order> orders, int limit) {
        Map<Long, TopProductItem> productMap = new HashMap<>();

        for (Order order : orders) {
            if ("CANCELLED".equalsIgnoreCase(getOrderStatus(order))) {
                continue;
            }

            Collection<?> items = readCollection(order, "items", "orderItems");
            if (items == null) continue;

            for (Object item : items) {
                Object productObj = readObject(item, "product");
                if (productObj == null) continue;

                Long productId = readLong(productObj, "id");
                if (productId == null) continue;

                String productName = readString(productObj, "name");
                String thumbnailUrl = readString(productObj, "thumbnailUrl", "imageUrl");

                Integer qtyVal = readInteger(item, "quantity");
                int qty = qtyVal != null ? qtyVal : 0;

                BigDecimal unitPrice = readBigDecimal(item, "priceAtPurchase", "price", "unitPrice");
                BigDecimal lineRevenue = unitPrice.multiply(BigDecimal.valueOf(qty));

                productMap.compute(productId, (id, existing) -> {
                    if (existing == null) {
                        return TopProductItem.builder()
                                .productId(id)
                                .productName(productName != null ? productName : "Sản phẩm #" + id)
                                .imageUrl(thumbnailUrl)
                                .soldQuantity(qty)
                                .revenue(lineRevenue)
                                .build();
                    }
                    existing.setSoldQuantity(existing.getSoldQuantity() + qty);
                    existing.setRevenue(existing.getRevenue().add(lineRevenue));
                    return existing;
                });
            }
        }

        return productMap.values().stream()
                .sorted(Comparator.comparingLong(TopProductItem::getSoldQuantity).reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }

    private AlertSummary buildOperationalAlerts(List<Order> allOrders) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime urgentThreshold = now.plusHours(2);

        // 1. Đơn sắp trễ hoặc quá hạn giao
        List<OrderAlertItem> lateRiskOrders = allOrders.stream()
                .filter(o -> !Set.of("COMPLETED", "CANCELLED").contains(getOrderStatus(o).toUpperCase()))
                .filter(o -> {
                    LocalDateTime delivery = getOrderDeliveryTime(o);
                    return delivery != null && !delivery.isAfter(urgentThreshold);
                })
                .sorted(Comparator.comparing(this::getOrderDeliveryTime))
                .limit(8)
                .map(o -> toAlertItem(
                        o,
                        getOrderDeliveryTime(o).isBefore(now) ? "Đã quá giờ hẹn giao" : "Sắp đến giờ giao (< 2h)"
                ))
                .toList();

        // 2. Thanh toán chưa xác nhận (đơn chưa hủy và payment_status == UNPAID)
        List<OrderAlertItem> unconfirmedPayments = allOrders.stream()
                .filter(o -> !"CANCELLED".equalsIgnoreCase(getOrderStatus(o)))
                .filter(o -> "UNPAID".equalsIgnoreCase(getOrderPaymentStatus(o)))
                .sorted(Comparator.comparing(this::getOrderCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(8)
                .map(o -> toAlertItem(o, "Chờ đối soát thanh toán (" + getOrderPaymentMethod(o) + ")"))
                .toList();

        // 3. Hoa / Sản phẩm tồn kho thấp (stock <= 10)
        List<LowStockItem> lowStockMaterials = productRepository.findAll().stream()
                .filter(p -> {
                    Integer stock = readInteger(p, "stock");
                    return stock != null && stock <= 10;
                })
                .sorted(Comparator.comparingInt(p -> {
                    Integer stock = readInteger(p, "stock");
                    return stock != null ? stock : 0;
                }))
                .limit(8)
                .map(p -> {
                    Long id = readLong(p, "id");
                    String name = readString(p, "name");
                    Integer stock = readInteger(p, "stock");
                    return LowStockItem.builder()
                            .id(id)
                            .name(name != null ? name : "Sản phẩm #" + id)
                            .unit("Bó / Kệ")
                            .currentStock(stock != null ? stock : 0)
                            .minThreshold(10)
                            .build();
                })
                .toList();

        return AlertSummary.builder()
                .lateRiskOrders(lateRiskOrders)
                .unconfirmedPayments(unconfirmedPayments)
                .lowStockMaterials(lowStockMaterials)
                .build();
    }

    private OrderAlertItem toAlertItem(Order o, String note) {
        Long id = readLong(o, "id");
        String code = readString(o, "orderCode");
        String receiverName = readString(o, "receiverName", "senderName");
        String receiverPhone = readString(o, "receiverPhone", "senderPhone");

        return OrderAlertItem.builder()
                .orderId(id)
                .orderCode(code != null ? code : "FC-" + id)
                .customerName(receiverName != null ? receiverName : "Khách lẻ")
                .customerPhone(receiverPhone != null ? receiverPhone : "")
                .totalAmount(getOrderFinalAmount(o))
                .status(getOrderStatus(o))
                .paymentMethod(getOrderPaymentMethod(o))
                .paymentStatus(getOrderPaymentStatus(o))
                .deliveryTime(getOrderDeliveryTime(o))
                .alertNote(note)
                .build();
    }

    // ==================== HELPER ĐỌC DỮ LIỆU TỪ ENTITY ====================

    private String getOrderStatus(Order o) {
        String status = readString(o, "status");
        return status != null ? status : "PENDING";
    }

    private String getOrderPaymentStatus(Order o) {
        String pStatus = readString(o, "paymentStatus");
        return pStatus != null ? pStatus : "UNPAID";
    }

    private String getOrderPaymentMethod(Order o) {
        String method = readString(o, "paymentMethod");
        return method != null ? method : "VIETQR";
    }

    private BigDecimal getOrderFinalAmount(Order o) {
        BigDecimal finalAmt = readBigDecimal(o, "finalAmount");
        return finalAmt.compareTo(BigDecimal.ZERO) > 0 ? finalAmt : readBigDecimal(o, "totalAmount");
    }

    private LocalDateTime getOrderCreatedAt(Order o) {
        return readDateTime(o, "createdAt");
    }

    private LocalDateTime getOrderDeliveryTime(Order o) {
        return readDateTime(o, "deliveryTime");
    }

    private Object readObject(Object target, String... fieldNames) {
        if (target == null) return null;
        Class<?> clazz = target.getClass();

        for (String name : fieldNames) {
            String cap = name.substring(0, 1).toUpperCase() + name.substring(1);
            for (String prefix : new String[]{"get", "is"}) {
                try {
                    Method m = clazz.getMethod(prefix + cap);
                    Object val = m.invoke(target);
                    if (val != null) return val;
                } catch (Exception ignored) {
                }
            }

            Class<?> current = clazz;
            while (current != null && current != Object.class) {
                try {
                    Field f = current.getDeclaredField(name);
                    f.setAccessible(true);
                    Object val = f.get(target);
                    if (val != null) return val;
                } catch (Exception ignored) {
                }
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private String readString(Object target, String... fieldNames) {
        Object val = readObject(target, fieldNames);
        return val != null ? val.toString() : null;
    }

    private Long readLong(Object target, String... fieldNames) {
        Object val = readObject(target, fieldNames);
        if (val instanceof Number num) return num.longValue();
        if (val != null) {
            try {
                return Long.parseLong(val.toString());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private Integer readInteger(Object target, String... fieldNames) {
        Object val = readObject(target, fieldNames);
        if (val instanceof Number num) return num.intValue();
        if (val != null) {
            try {
                return Integer.parseInt(val.toString());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private BigDecimal readBigDecimal(Object target, String... fieldNames) {
        Object val = readObject(target, fieldNames);
        if (val instanceof BigDecimal bd) return bd;
        if (val instanceof Number num) return BigDecimal.valueOf(num.doubleValue());
        if (val != null) {
            try {
                return new BigDecimal(val.toString());
            } catch (NumberFormatException ignored) {
            }
        }
        return BigDecimal.ZERO;
    }

    private LocalDateTime readDateTime(Object target, String... fieldNames) {
        Object val = readObject(target, fieldNames);
        if (val instanceof LocalDateTime ldt) return ldt;
        if (val instanceof LocalDate ld) return ld.atStartOfDay();
        return null;
    }

    private Collection<?> readCollection(Object target, String... fieldNames) {
        Object val = readObject(target, fieldNames);
        if (val instanceof Collection<?> col) return col;
        return null;
    }
}