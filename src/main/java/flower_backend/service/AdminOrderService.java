package flower_backend.service;

import flower_backend.dto.AdminOrderDtos.*;
import flower_backend.entity.Order;
import flower_backend.entity.Order.OrderStatus;
import flower_backend.entity.Order.PaymentMethod;
import flower_backend.entity.Order.PaymentStatus;
import flower_backend.entity.OrderItem;
import flower_backend.entity.OrderStatusLog;
import flower_backend.entity.Product;
import flower_backend.repository.OrderRepository;
import flower_backend.repository.OrderStatusLogRepository;
import flower_backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminOrderService {

    private static final BigDecimal DEPOSIT_PERCENT = new BigDecimal("30");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final OrderRepository orderRepository;
    private final OrderStatusLogRepository statusLogRepository;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;

    // Luồng chuyển trạng thái hợp lệ (State Machine) cho 8 cột Kanban
    private static final Map<OrderStatus, List<OrderStatus>> VALID_TRANSITIONS = Map.of(
            OrderStatus.PENDING, List.of(OrderStatus.CONFIRMED, OrderStatus.CANCELLED),
            OrderStatus.CONFIRMED, List.of(OrderStatus.PREPARING, OrderStatus.CANCELLED),
            OrderStatus.PREPARING, List.of(OrderStatus.WAITING_APPROVAL, OrderStatus.READY_FOR_DELIVERY, OrderStatus.CANCELLED),
            OrderStatus.WAITING_APPROVAL, List.of(OrderStatus.READY_FOR_DELIVERY, OrderStatus.PREPARING, OrderStatus.CANCELLED),
            OrderStatus.READY_FOR_DELIVERY, List.of(OrderStatus.DELIVERING, OrderStatus.CANCELLED),
            OrderStatus.DELIVERING, List.of(OrderStatus.COMPLETED, OrderStatus.CANCELLED),
            OrderStatus.COMPLETED, List.of(),
            OrderStatus.CANCELLED, List.of()
    );

    public List<OrderBoardItemDto> getLiveOrders(
            String keyword,
            LocalDate date,
            String status,
            String paymentStatus,
            String deliveryType
    ) {
        OperatorInfo operator = getCurrentOperator();
        String kw = (keyword != null && !keyword.isBlank()) ? keyword.trim().toLowerCase() : null;
        Map<Long, DepositRow> depositMap = loadDepositMap();

        return orderRepository.findAll().stream()
                .filter(o -> filterByDate(o, date))
                .filter(o -> filterByStatus(o, status))
                .filter(o -> filterByPaymentStatus(o, paymentStatus))
                .filter(o -> filterByDeliveryType(o, deliveryType))
                .filter(o -> filterByKeyword(o, kw))
                .map(o -> toBoardItemDto(o, operator, depositMap.get(o.getId())))
                .sorted(this::comparePriority)
                .toList();
    }

    public OrderDetailDto getOrderDetail(Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        OperatorInfo operator = getCurrentOperator();
        DepositRow depositRow = loadDepositRow(orderId);
        OrderBoardItemDto summary = toBoardItemDto(order, operator, depositRow);

        List<OrderItem> rawItems = order.getItems() != null ? order.getItems() : List.of();
        List<OrderItemDetailDto> items = rawItems.stream()
                .map(item -> {
                    Product p = item.getProduct();
                    int qty = item.getQuantity() != null ? item.getQuantity() : 1;
                    BigDecimal unitPrice = readItemPrice(item);
                    String variant = readItemVariant(item);

                    return OrderItemDetailDto.builder()
                            .id(item.getId())
                            .productId(p != null ? p.getId() : null)
                            .productName(p != null ? p.getName() : "Sản phẩm hoa")
                            .thumbnailUrl(p != null ? p.getThumbnailUrl() : null)
                            .variantName(variant)
                            .quantity(qty)
                            .priceAtPurchase(unitPrice)
                            .lineTotal(unitPrice.multiply(BigDecimal.valueOf(qty)))
                            .build();
                })
                .toList();

        List<StatusLogDto> logs = statusLogRepository.findByOrderIdOrderByCreatedAtDesc(orderId).stream()
                .map(l -> StatusLogDto.builder()
                        .id(l.getId())
                        .fromStatus(l.getFromStatus())
                        .toStatus(l.getToStatus())
                        .changedByName(l.getChangedByName())
                        .changedByRole(l.getChangedByRole())
                        .note(l.getNote())
                        .createdAt(l.getCreatedAt())
                        .build())
                .toList();

        return OrderDetailDto.builder()
                .summary(summary)
                .totalAmount(order.getTotalAmount() != null ? order.getTotalAmount() : BigDecimal.ZERO)
                .shippingFee(order.getShippingFee() != null ? order.getShippingFee() : BigDecimal.ZERO)
                .discountAmount(order.getDiscountAmount() != null ? order.getDiscountAmount() : BigDecimal.ZERO)
                .items(items)
                .logs(logs)
                .build();
    }

    @Transactional
    public OrderBoardItemDto transitionOrderStatus(Long orderId, UpdateOrderStatusRequest request) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        OperatorInfo operator = getCurrentOperator();
        OrderStatus currentStatus = order.getStatus() != null ? order.getStatus() : OrderStatus.PENDING;

        OrderStatus targetStatus;
        try {
            targetStatus = OrderStatus.valueOf(request.getTargetStatus().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trạng thái không hợp lệ: " + request.getTargetStatus());
        }

        if (currentStatus == targetStatus) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đơn hàng đã ở trạng thái " + targetStatus);
        }

        // 1. Kiểm tra luồng trạng thái hợp lệ
        List<OrderStatus> validNext = VALID_TRANSITIONS.getOrDefault(currentStatus, List.of());
        if (!validNext.contains(targetStatus)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Không thể chuyển trực tiếp từ [" + currentStatus + "] sang [" + targetStatus + "]"
            );
        }

        // 2. Kiểm tra phân quyền theo vai trò (ADMIN vs FLORIST)
        if (!isRolePermittedForTransition(operator.role(), currentStatus, targetStatus)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Tài khoản quyền [" + operator.role() + "] không được phép hủy đơn ở giai đoạn này."
            );
        }

        // 3. Hủy đơn bắt buộc nhập lý do
        if (targetStatus == OrderStatus.CANCELLED && (request.getNote() == null || request.getNote().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập lý do từ chối / hủy đơn hàng.");
        }

        // 4. Cập nhật trạng thái đơn
        order.setStatus(targetStatus);
        LocalDateTime now = LocalDateTime.now();
        String auditNote = (request.getNote() != null && !request.getNote().isBlank())
                ? request.getNote().trim()
                : buildDefaultTransitionNote(targetStatus);

        DepositRow depositRow = loadDepositRow(orderId);

        if (targetStatus == OrderStatus.COMPLETED
                && order.getPaymentMethod() == PaymentMethod.COD
                && order.getPaymentStatus() == PaymentStatus.UNPAID) {
            order.setPaymentStatus(PaymentStatus.PAID);
            DepositInfo depositInfo = resolveDepositInfo(order, resolveFinalAmount(order), depositRow);
            depositRow = markDepositPaidInDb(orderId, depositInfo, now);
            auditNote += " (Tự động xác nhận đã thu đủ tiền COD)";
        }

        orderRepository.save(order);

        // 5. Ghi nhật ký Audit Log
        statusLogRepository.save(OrderStatusLog.builder()
                .order(order)
                .fromStatus(currentStatus.name())
                .toStatus(targetStatus.name())
                .changedById(operator.userId())
                .changedByName(operator.fullName())
                .changedByRole(operator.role())
                .note(auditNote)
                .createdAt(now)
                .build());

        return toBoardItemDto(order, operator, depositRow);
    }

    @Transactional
    public OrderBoardItemDto confirmOrderDeposit(Long orderId) {
        OperatorInfo operator = getCurrentOperator();
        if (!"ADMIN".equals(operator.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Quản trị viên (ADMIN) mới có quyền xác nhận thu tiền cọc.");
        }

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể xác nhận thu cọc cho đơn hàng đã hủy.");
        }
        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đơn hàng này đã thanh toán đầy đủ trước đó.");
        }
        if (order.getPaymentStatus() == PaymentStatus.REFUNDED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đơn hàng này đã được hoàn tiền.");
        }

        DepositRow currentRow = loadDepositRow(orderId);
        DepositInfo info = resolveDepositInfo(order, resolveFinalAmount(order), currentRow);

        if ("PAID".equalsIgnoreCase(info.depositStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đơn hàng này đã được xác nhận thu tiền cọc trước đó.");
        }
        if (info.depositAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đơn hàng này không có khoản tiền cọc cần xác nhận.");
        }

        LocalDateTime now = LocalDateTime.now();
        DepositRow updatedRow = markDepositPaidInDb(orderId, info, now);

        String currentSt = order.getStatus() != null ? order.getStatus().name() : "PENDING";
        statusLogRepository.save(OrderStatusLog.builder()
                .order(order)
                .fromStatus(currentSt)
                .toStatus(currentSt)
                .changedById(operator.userId())
                .changedByName(operator.fullName())
                .changedByRole(operator.role())
                .note("Xác nhận đã thu tiền cọc 30% (" + formatVnd(info.depositAmount()) + " đ)")
                .createdAt(now)
                .build());

        return toBoardItemDto(order, operator, updatedRow);
    }

    @Transactional
    public OrderBoardItemDto confirmOrderPayment(Long orderId) {
        OperatorInfo operator = getCurrentOperator();
        if (!"ADMIN".equals(operator.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Quản trị viên (ADMIN) mới có quyền xác nhận thanh toán.");
        }

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đơn hàng này đã được thanh toán trước đó.");
        }

        BigDecimal finalAmt = resolveFinalAmount(order);
        DepositRow currentRow = loadDepositRow(orderId);
        DepositInfo info = resolveDepositInfo(order, finalAmt, currentRow);
        boolean wasDepositPaid = "PAID".equalsIgnoreCase(info.depositStatus());

        LocalDateTime now = LocalDateTime.now();
        order.setPaymentStatus(PaymentStatus.PAID);
        orderRepository.save(order);

        DepositRow updatedRow = markDepositPaidInDb(orderId, info, now);

        String paymentNote = (order.getPaymentMethod() == PaymentMethod.COD && wasDepositPaid)
                ? "Xác nhận đã thu phần còn lại COD 70% (" + formatVnd(info.remainingAmount()) + " đ)"
                : "Xác nhận đã nhận thanh toán đủ (" + order.getPaymentMethod() + " - " + formatVnd(finalAmt) + " đ)";

        String currentSt = order.getStatus() != null ? order.getStatus().name() : "PENDING";
        statusLogRepository.save(OrderStatusLog.builder()
                .order(order)
                .fromStatus(currentSt)
                .toStatus(currentSt)
                .changedById(operator.userId())
                .changedByName(operator.fullName())
                .changedByRole(operator.role())
                .note(paymentNote)
                .createdAt(now)
                .build());

        return toBoardItemDto(order, operator, updatedRow);
    }

    public OrderSyncCheckDto checkServerOrderSync() {
        List<Order> all = orderRepository.findAll();
        Order latest = all.stream()
                .max(Comparator.comparing(Order::getId))
                .orElse(null);

        long pendingCount = all.stream()
                .filter(o -> o.getStatus() == OrderStatus.PENDING)
                .count();

        long activeCount = all.stream()
                .filter(o -> o.getStatus() != OrderStatus.COMPLETED && o.getStatus() != OrderStatus.CANCELLED)
                .count();

        return OrderSyncCheckDto.builder()
                .latestOrderId(latest != null ? latest.getId() : 0L)
                .latestOrderCode(latest != null ? latest.getOrderCode() : null)
                .pendingCount(pendingCount)
                .totalActiveCount(activeCount)
                .serverTime(LocalDateTime.now())
                .build();
    }

    // ==================== ĐỌC & CẬP NHẬT CỘT CỌC (orders) ====================

    private record DepositRow(
            BigDecimal depositAmount,
            BigDecimal remainingAmount,
            String depositStatus,
            LocalDateTime depositPaidAt
    ) {}

    private record DepositInfo(
            BigDecimal depositAmount,
            BigDecimal remainingAmount,
            String depositStatus,
            LocalDateTime depositPaidAt
    ) {}

    private Map<Long, DepositRow> loadDepositMap() {
        Map<Long, DepositRow> map = new HashMap<>();
        jdbcTemplate.query(
                """
                SELECT id, deposit_amount, remaining_amount, deposit_status, deposit_paid_at
                FROM orders
                """,
                rs -> {
                    long id = rs.getLong("id");
                    Timestamp ts = rs.getTimestamp("deposit_paid_at");
                    map.put(id, new DepositRow(
                            rs.getBigDecimal("deposit_amount"),
                            rs.getBigDecimal("remaining_amount"),
                            rs.getString("deposit_status"),
                            ts != null ? ts.toLocalDateTime() : null
                    ));
                }
        );
        return map;
    }

    private DepositRow loadDepositRow(Long orderId) {
        List<DepositRow> rows = jdbcTemplate.query(
                """
                SELECT deposit_amount, remaining_amount, deposit_status, deposit_paid_at
                FROM orders
                WHERE id = ?
                LIMIT 1
                """,
                (rs, rowNum) -> {
                    Timestamp ts = rs.getTimestamp("deposit_paid_at");
                    return new DepositRow(
                            rs.getBigDecimal("deposit_amount"),
                            rs.getBigDecimal("remaining_amount"),
                            rs.getString("deposit_status"),
                            ts != null ? ts.toLocalDateTime() : null
                    );
                },
                orderId
        );
        return rows.isEmpty() ? null : rows.get(0);
    }

    private DepositInfo resolveDepositInfo(Order o, BigDecimal finalAmt, DepositRow row) {
        PaymentMethod method = o.getPaymentMethod();
        PaymentStatus payStatus = o.getPaymentStatus();
        BigDecimal safeFinal = (finalAmt != null ? finalAmt : BigDecimal.ZERO).setScale(0, RoundingMode.HALF_UP);

        BigDecimal storedDeposit = (row != null && row.depositAmount() != null)
                ? row.depositAmount().setScale(0, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        BigDecimal storedRemaining = (row != null && row.remainingAmount() != null)
                ? row.remainingAmount().setScale(0, RoundingMode.HALF_UP)
                : null;
        String depositStatus = (row != null && row.depositStatus() != null && !row.depositStatus().isBlank())
                ? row.depositStatus()
                : "UNPAID";
        LocalDateTime depositPaidAt = row != null ? row.depositPaidAt() : null;

        if (payStatus == PaymentStatus.PAID && "UNPAID".equalsIgnoreCase(depositStatus)) {
            depositStatus = "PAID";
        }

        if (storedDeposit.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal remaining = (storedRemaining != null && storedRemaining.compareTo(BigDecimal.ZERO) >= 0)
                    ? storedRemaining
                    : safeFinal.subtract(storedDeposit).max(BigDecimal.ZERO);
            return new DepositInfo(storedDeposit, remaining, depositStatus, depositPaidAt);
        }

        // Fallback tự tính 30% / 70% cho các đơn COD cũ chưa có dữ liệu deposit_amount trong DB
        if (method == PaymentMethod.COD) {
            BigDecimal calcDeposit = safeFinal
                    .multiply(DEPOSIT_PERCENT)
                    .divide(HUNDRED, 0, RoundingMode.HALF_UP);
            BigDecimal calcRemaining = safeFinal.subtract(calcDeposit).max(BigDecimal.ZERO);
            return new DepositInfo(calcDeposit, calcRemaining, depositStatus, depositPaidAt);
        }

        return new DepositInfo(BigDecimal.ZERO, safeFinal, depositStatus, depositPaidAt);
    }

    private DepositRow markDepositPaidInDb(Long orderId, DepositInfo info, LocalDateTime now) {
        LocalDateTime effectivePaidAt = info.depositPaidAt() != null ? info.depositPaidAt() : now;
        jdbcTemplate.update(
                """
                UPDATE orders
                SET deposit_amount = ?,
                    remaining_amount = ?,
                    deposit_status = 'PAID',
                    deposit_paid_at = COALESCE(deposit_paid_at, ?)
                WHERE id = ?
                """,
                info.depositAmount(),
                info.remainingAmount(),
                Timestamp.valueOf(now),
                orderId
        );
        return new DepositRow(info.depositAmount(), info.remainingAmount(), "PAID", effectivePaidAt);
    }

    private BigDecimal resolveFinalAmount(Order o) {
        return (o.getFinalAmount() != null && o.getFinalAmount().compareTo(BigDecimal.ZERO) > 0)
                ? o.getFinalAmount()
                : (o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO);
    }

    private String formatVnd(BigDecimal amount) {
        BigDecimal safe = (amount != null ? amount : BigDecimal.ZERO).setScale(0, RoundingMode.HALF_UP);
        return String.format(Locale.US, "%,.0f", safe).replace(',', '.');
    }

    // ==================== PHÂN QUYỀN & LUỒNG TRẠNG THÁI ====================

    private boolean isRolePermittedForTransition(String role, OrderStatus fromStatus, OrderStatus toStatus) {
        if ("ADMIN".equals(role)) {
            return true;
        }
        if ("FLORIST".equals(role)) {
            if (toStatus == OrderStatus.CANCELLED) {
                return fromStatus == OrderStatus.PENDING;
            }
            return true;
        }
        return false;
    }

    private List<String> getAllowedNextStatusesForOperator(Order order, OperatorInfo operator) {
        OrderStatus current = order.getStatus() != null ? order.getStatus() : OrderStatus.PENDING;
        boolean requirePreview = Boolean.TRUE.equals(order.getRequirePhotoPreview());

        return VALID_TRANSITIONS.getOrDefault(current, List.of()).stream()
                .filter(next -> isRolePermittedForTransition(operator.role(), current, next))
                .filter(next -> {
                    if (current == OrderStatus.PREPARING && next == OrderStatus.READY_FOR_DELIVERY && requirePreview) {
                        return "ADMIN".equals(operator.role());
                    }
                    return true;
                })
                .map(Enum::name)
                .toList();
    }

    private String buildDefaultTransitionNote(OrderStatus to) {
        return switch (to) {
            case CONFIRMED -> "Xác nhận tiếp nhận đơn hàng";
            case PREPARING -> "Florist bắt đầu cắm hoa";
            case WAITING_APPROVAL -> "Hoàn tất cắm hoa, chuyển sang chờ duyệt ảnh";
            case READY_FOR_DELIVERY -> "Đã duyệt mẫu hoa, sẵn sàng bàn giao vận chuyển";
            case DELIVERING -> "Đã giao đơn cho nhân viên giao hàng";
            case COMPLETED -> "Giao hoa thành công cho người nhận";
            case CANCELLED -> "Hủy đơn hàng";
            default -> "Cập nhật trạng thái sang " + to.name();
        };
    }

    // ==================== BỘ LỌC & ƯU TIÊN SLA ====================

    private boolean filterByDate(Order o, LocalDate date) {
        if (date == null) return true;
        LocalDateTime from = date.atStartOfDay();
        LocalDateTime to = date.atTime(LocalTime.MAX);
        boolean matchDelivery = o.getDeliveryTime() != null && !o.getDeliveryTime().isBefore(from) && !o.getDeliveryTime().isAfter(to);
        boolean matchCreated = o.getCreatedAt() != null && !o.getCreatedAt().isBefore(from) && !o.getCreatedAt().isAfter(to);
        return matchDelivery || matchCreated;
    }

    private boolean filterByStatus(Order o, String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) return true;
        return o.getStatus() != null && status.equalsIgnoreCase(o.getStatus().name());
    }

    private boolean filterByPaymentStatus(Order o, String paymentStatus) {
        if (paymentStatus == null || paymentStatus.isBlank() || "ALL".equalsIgnoreCase(paymentStatus)) return true;
        return o.getPaymentStatus() != null && paymentStatus.equalsIgnoreCase(o.getPaymentStatus().name());
    }

    private boolean filterByDeliveryType(Order o, String deliveryType) {
        if (deliveryType == null || deliveryType.isBlank() || "ALL".equalsIgnoreCase(deliveryType)) return true;
        return deliveryType.equalsIgnoreCase(resolveDeliveryType(o));
    }

    private boolean filterByKeyword(Order o, String kw) {
        if (kw == null) return true;
        return contains(o.getOrderCode(), kw)
                || contains(o.getSenderName(), kw)
                || contains(o.getSenderPhone(), kw)
                || contains(o.getReceiverName(), kw)
                || contains(o.getReceiverPhone(), kw)
                || contains(o.getShippingAddress(), kw);
    }

    private boolean contains(String source, String kw) {
        return source != null && source.toLowerCase().contains(kw);
    }

    private int comparePriority(OrderBoardItemDto a, OrderBoardItemDto b) {
        int slaRankA = getSlaPriorityRank(a.getSlaLevel());
        int slaRankB = getSlaPriorityRank(b.getSlaLevel());
        if (slaRankA != slaRankB) {
            return Integer.compare(slaRankA, slaRankB);
        }

        boolean fastA = "FAST_90M".equals(a.getDeliveryType());
        boolean fastB = "FAST_90M".equals(b.getDeliveryType());
        if (fastA != fastB) {
            return fastA ? -1 : 1;
        }

        if (a.getDeliveryTime() != null && b.getDeliveryTime() != null) {
            return a.getDeliveryTime().compareTo(b.getDeliveryTime());
        }
        return Long.compare(b.getId(), a.getId());
    }

    private int getSlaPriorityRank(String slaLevel) {
        return switch (slaLevel) {
            case "OVERDUE" -> 0;
            case "URGENT" -> 1;
            case "WARNING" -> 2;
            case "NORMAL" -> 3;
            default -> 4;
        };
    }

    private OrderBoardItemDto toBoardItemDto(Order o, OperatorInfo operator, DepositRow depositRow) {
        OrderStatus status = o.getStatus() != null ? o.getStatus() : OrderStatus.PENDING;
        String deliveryType = resolveDeliveryType(o);
        LocalDateTime createdAt = o.getCreatedAt();
        LocalDateTime deadline = o.getDeliveryTime();

        if ("FAST_90M".equals(deliveryType) && createdAt != null) {
            LocalDateTime sla90Deadline = createdAt.plusMinutes(90);
            if (deadline == null || sla90Deadline.isBefore(deadline)) {
                deadline = sla90Deadline;
            }
        }

        long remainingMinutes = 999L;
        String slaLevel = "COMPLETED";

        if (status != OrderStatus.COMPLETED && status != OrderStatus.CANCELLED && deadline != null) {
            remainingMinutes = Duration.between(LocalDateTime.now(), deadline).toMinutes();
            if (remainingMinutes < 0) {
                slaLevel = "OVERDUE";
            } else if (remainingMinutes <= 30) {
                slaLevel = "URGENT";
            } else if (remainingMinutes <= 60) {
                slaLevel = "WARNING";
            } else {
                slaLevel = "NORMAL";
            }
        }

        List<OrderItem> items = o.getItems() != null ? o.getItems() : List.of();
        int totalQty = items.stream()
                .mapToInt(it -> it.getQuantity() != null ? it.getQuantity() : 1)
                .sum();

        String itemsSummary = items.stream()
                .map(it -> {
                    String pName = it.getProduct() != null ? it.getProduct().getName() : "Hoa tươi";
                    int q = it.getQuantity() != null ? it.getQuantity() : 1;
                    return pName + " x" + q;
                })
                .collect(Collectors.joining(", "));

        BigDecimal finalAmt = resolveFinalAmount(o);
        DepositInfo depositInfo = resolveDepositInfo(o, finalAmt, depositRow);

        return OrderBoardItemDto.builder()
                .id(o.getId())
                .orderCode(o.getOrderCode())
                .senderName(o.getSenderName())
                .senderPhone(o.getSenderPhone())
                .receiverName(o.getReceiverName())
                .receiverPhone(o.getReceiverPhone())
                .shippingAddress(o.getShippingAddress())
                .deliveryTime(deadline)
                .createdAt(createdAt)
                .finalAmount(finalAmt)
                .depositAmount(depositInfo.depositAmount())
                .remainingAmount(depositInfo.remainingAmount())
                .depositStatus(depositInfo.depositStatus())
                .depositPaidAt(depositInfo.depositPaidAt())
                .paymentMethod(o.getPaymentMethod() != null ? o.getPaymentMethod().name() : "VIETQR")
                .paymentStatus(o.getPaymentStatus() != null ? o.getPaymentStatus().name() : "UNPAID")
                .status(status.name())
                .deliveryType(deliveryType)
                .requirePhotoPreview(Boolean.TRUE.equals(o.getRequirePhotoPreview()))
                .isAnonymous(Boolean.TRUE.equals(o.getIsAnonymous()))
                .cardMessage(o.getCardMessage())
                .bannerMessage(o.getBannerMessage())
                .slaRemainingMinutes(remainingMinutes)
                .slaLevel(slaLevel)
                .itemCount(totalQty)
                .itemsSummary(itemsSummary.isBlank() ? "Đơn hoa thiết kế" : itemsSummary)
                .allowedNextStatuses(getAllowedNextStatusesForOperator(o, operator))
                .build();
    }

    private String resolveDeliveryType(Order o) {
        if (o.getItems() != null) {
            for (OrderItem item : o.getItems()) {
                Product p = item.getProduct();
                if (p != null && p.getDeliverySla() == Product.DeliverySla.FAST_90M) {
                    return "FAST_90M";
                }
            }
        }
        if (o.getCreatedAt() != null && o.getDeliveryTime() != null
                && Duration.between(o.getCreatedAt(), o.getDeliveryTime()).toMinutes() <= 110) {
            return "FAST_90M";
        }
        return "PRE_ORDER_3H";
    }

    // ==================== OPERATOR & ITEM HELPERS ====================

    private record OperatorInfo(Long userId, String fullName, String role) {}

    private OperatorInfo getCurrentOperator() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return new OperatorInfo(null, "Hệ thống", "ADMIN");
        }
        String email = auth.getName();
        String role = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring(5))
                .findFirst()
                .orElse("FLORIST");

        return userRepository.findByEmail(email)
                .map(u -> new OperatorInfo(u.getId(), u.getFullName(), u.getRole().name()))
                .orElse(new OperatorInfo(null, email, role));
    }

    private BigDecimal readItemPrice(OrderItem item) {
        for (String getter : new String[]{"getPriceAtPurchase", "getPrice", "getUnitPrice"}) {
            try {
                Method m = item.getClass().getMethod(getter);
                Object val = m.invoke(item);
                if (val instanceof BigDecimal bd) return bd;
            } catch (Exception ignored) {
            }
        }
        return BigDecimal.ZERO;
    }

    private String readItemVariant(OrderItem item) {
        try {
            Method m = item.getClass().getMethod("getVariantName");
            Object val = m.invoke(item);
            if (val != null) return val.toString();
        } catch (Exception ignored) {
        }
        return "Tiêu chuẩn";
    }
}