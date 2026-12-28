package flower_backend.service;

import flower_backend.dto.OrderTrackingDtos.*;
import flower_backend.entity.Order;
import flower_backend.entity.Order.OrderStatus;
import flower_backend.entity.OrderItem;
import flower_backend.entity.OrderStatusLog;
import flower_backend.entity.Product;
import flower_backend.entity.User;
import flower_backend.repository.OrderRepository;
import flower_backend.repository.OrderStatusLogRepository;
import flower_backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderTrackingService {

    private static final DateTimeFormatter HH_MM_FMT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final OrderRepository orderRepository;
    private final OrderStatusLogRepository statusLogRepository;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;
    private final OrderMediaStorageService mediaStorageService;

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${app.approval.auto-minutes:15}")
    private int autoApproveMinutes;

    private volatile Set<String> cachedOrderColumns;
    private volatile String cachedUserPhoneColumn;
    private volatile boolean userPhoneColumnResolved;

    // ==================== 1. KHÁCH CÓ TÀI KHOẢN ====================

    @Transactional(readOnly = true)
    public List<AccountOrderSummaryDto> getMyOrders(String keyword) {
        User user = getAuthenticatedUser();
        String kwClean = (keyword != null)
                ? keyword.trim().replaceFirst("^#+", "").trim().toLowerCase(Locale.ROOT)
                : "";
        String kw = kwClean.isBlank() ? null : kwClean;
        String userPhone = normalizePhone(readOptionalString(user, "getPhone", "getPhoneNumber"));
        String userEmail = user.getEmail() != null ? user.getEmail().trim().toLowerCase(Locale.ROOT) : "";

        Map<Long, Long> userIdMap = loadOptionalColumnLongMap("user_id");
        Map<Long, String> buyerEmailMap = loadOptionalEmailMap();
        Set<Long> waitingApprovalOrderIds = loadOrderIdsWithPendingApproval();
        Set<Long> proofOrderIds = loadOrderIdsWithMediaType("DELIVERY_PROOF");

        return orderRepository.findAll().stream()
                .filter(o -> isOwnedByUser(o, user.getId(), userEmail, userPhone, userIdMap.get(o.getId()), buyerEmailMap.get(o.getId())))
                .filter(o -> kw == null
                        || contains(o.getOrderCode(), kw)
                        || contains(o.getSenderPhone(), kw)
                        || contains(o.getReceiverPhone(), kw)
                        || contains(o.getReceiverName(), kw))
                .sorted(Comparator.comparing(Order::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(o -> toAccountSummary(o, waitingApprovalOrderIds.contains(o.getId()), proofOrderIds.contains(o.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderTrackingDto getMyOrderDetail(Long orderId) {
        User user = getAuthenticatedUser();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."));
        assertOwnedByUser(order, user);
        return buildTrackingDto(order);
    }

    @Transactional
    public OrderTrackingDto approveByAccount(Long orderId, ApprovalDecisionRequest request) {
        User user = getAuthenticatedUser();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."));
        assertOwnedByUser(order, user);
        processApprovalDecision(order, request.getApprovalId(), "APPROVED", request.getFeedback(),
                "ACCOUNT", user.getFullName(), user.getId());
        return buildTrackingDto(order);
    }

    @Transactional
    public OrderTrackingDto requestRevisionByAccount(Long orderId, RevisionRequest request) {
        User user = getAuthenticatedUser();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."));
        assertOwnedByUser(order, user);
        processApprovalDecision(order, request.getApprovalId(), "REVISION_REQUESTED", request.getFeedback(),
                "ACCOUNT", user.getFullName(), user.getId());
        return buildTrackingDto(order);
    }

    // ==================== 2. KHÁCH KHÔNG CÓ TÀI KHOẢN ====================

    @Transactional(readOnly = true)
    public OrderTrackingDto lookupGuestOrder(String orderCode, String phone) {
        Order order = verifyGuestOrder(orderCode, phone);
        return buildTrackingDto(order);
    }

    @Transactional
    public OrderTrackingDto approveByGuest(GuestApproveRequest request) {
        Order order = verifyGuestOrder(request.getOrderCode(), request.getPhone());
        processApprovalDecision(order, request.getApprovalId(), "APPROVED", request.getFeedback(),
                "GUEST_PHONE", order.getSenderName() != null ? order.getSenderName() : "Khách hàng", null);
        return buildTrackingDto(order);
    }

    @Transactional
    public OrderTrackingDto requestRevisionByGuest(GuestRevisionRequest request) {
        Order order = verifyGuestOrder(request.getOrderCode(), request.getPhone());
        processApprovalDecision(order, request.getApprovalId(), "REVISION_REQUESTED", request.getFeedback(),
                "GUEST_PHONE", order.getSenderName() != null ? order.getSenderName() : "Khách hàng", null);
        return buildTrackingDto(order);
    }

    // ==================== 3. TRẢ ẢNH QUA SIGNED URL ====================

    public record ServedMedia(byte[] bytes, String contentType, String downloadName) {}

    @Transactional(readOnly = true)
    public ServedMedia serveSignedMedia(Long mediaId, Long orderId, long expEpoch, String sig) {
        mediaStorageService.verifySignedLink(mediaId, orderId, expEpoch, sig);

        var rows = jdbcTemplate.queryForList(
                """
                SELECT storage_key, content_type
                FROM order_media
                WHERE id = ? AND order_id = ?
                LIMIT 1
                """,
                mediaId, orderId
        );
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh hợp lệ.");
        }

        Object rawStorageKey = rows.get(0).get("storage_key");
        if (rawStorageKey == null || String.valueOf(rawStorageKey).isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh hợp lệ.");
        }
        String storageKey = String.valueOf(rawStorageKey);

        Object rawContentType = rows.get(0).get("content_type");
        String contentType = (rawContentType != null && !String.valueOf(rawContentType).isBlank())
                ? String.valueOf(rawContentType)
                : "application/octet-stream";

        byte[] bytes = mediaStorageService.loadBytes(storageKey);
        return new ServedMedia(bytes, contentType, "doflorist-" + mediaId + mediaStorageService.extensionFor(contentType));
    }

    // ==================== 4. ADMIN / FLORIST UPLOAD ẢNH ====================

    @Transactional(readOnly = true)
    public AdminOrderMediaSummaryDto getAdminOrderMedia(Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));
        List<MediaItemDto> previews = loadMediaDtos(orderId, "FINAL_PREVIEW");
        List<MediaItemDto> proofs = loadMediaDtos(orderId, "DELIVERY_PROOF");
        List<ApprovalRecordDto> history = loadApprovalHistory(orderId);
        ApprovalRecordDto active = findActiveApproval(history);

        return AdminOrderMediaSummaryDto.builder()
                .orderId(order.getId())
                .orderCode(order.getOrderCode())
                .status(order.getStatus() != null ? order.getStatus().name() : "PENDING")
                .activeApproval(active)
                .previewPhotos(previews)
                .deliveryProofPhotos(proofs)
                .approvalHistory(history)
                .build();
    }

    @Transactional
    public AdminOrderMediaSummaryDto uploadOrderMedia(
            Long orderId,
            String mediaTypeRaw,
            MultipartFile file,
            String note,
            boolean autoApproveAfter15m,
            boolean completeOnProof
    ) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể tải ảnh cho đơn hàng đã hủy.");
        }

        String mediaType = (mediaTypeRaw == null ? "" : mediaTypeRaw.trim().toUpperCase(Locale.ROOT));
        if (!"FINAL_PREVIEW".equals(mediaType) && !"DELIVERY_PROOF".equals(mediaType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại ảnh phải là FINAL_PREVIEW hoặc DELIVERY_PROOF.");
        }

        OperatorInfo operator = getCurrentOperator();
        OrderMediaStorageService.StoredFile stored = mediaStorageService.storeImage(file);
        LocalDateTime now = LocalDateTime.now();

        KeyHolder keyHolder = new GeneratedKeyHolder();
        String safeNote = (note != null && !note.isBlank()) ? note.trim() : null;
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    """
                    INSERT INTO order_media
                        (order_id, media_type, storage_key, original_filename, content_type, file_size,
                         uploaded_by_id, uploaded_by_name, uploaded_by_role, note, is_active, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setLong(1, orderId);
            ps.setString(2, mediaType);
            ps.setString(3, stored.storageKey());
            ps.setString(4, stored.originalFilename());
            ps.setString(5, stored.contentType());
            ps.setLong(6, stored.fileSize());
            if (operator.userId() != null) ps.setLong(7, operator.userId()); else ps.setNull(7, java.sql.Types.BIGINT);
            ps.setString(8, operator.fullName());
            ps.setString(9, operator.role());
            ps.setString(10, safeNote);
            ps.setTimestamp(11, Timestamp.valueOf(now));
            return ps;
        }, keyHolder);

        Long mediaId = Objects.requireNonNull(keyHolder.getKey()).longValue();
        OrderStatus currentStatus = order.getStatus() != null ? order.getStatus() : OrderStatus.PENDING;

        if ("FINAL_PREVIEW".equals(mediaType)) {
            // Đánh dấu các lượt chờ cũ thành SUPERSEDED
            jdbcTemplate.update(
                    """
                    UPDATE order_photo_approvals
                    SET decision = 'SUPERSEDED', decided_at = ?
                    WHERE order_id = ? AND decision = 'PENDING'
                    """,
                    Timestamp.valueOf(now), orderId
            );

            LocalDateTime deadline = autoApproveAfter15m ? now.plusMinutes(autoApproveMinutes) : null;
            String noticeText = autoApproveAfter15m
                    ? "Vui lòng duyệt ảnh trước " + deadline.format(HH_MM_FMT)
                    + ". Sau " + autoApproveMinutes + " phút không phản hồi, hệ thống sẽ tự động duyệt mẫu hoa để kịp khung giờ giao."
                    : "Vui lòng xem ảnh thành phẩm và chọn Đồng ý giao hoặc Yêu cầu chỉnh sửa.";

            jdbcTemplate.update(
                    """
                    INSERT INTO order_photo_approvals
                        (order_id, media_id, decision, auto_approve_enabled, notice_text, approval_deadline_at, created_at)
                    VALUES (?, ?, 'PENDING', ?, ?, ?, ?)
                    """,
                    orderId,
                    mediaId,
                    autoApproveAfter15m ? 1 : 0,
                    noticeText,
                    deadline != null ? Timestamp.valueOf(deadline) : null,
                    Timestamp.valueOf(now)
            );

            if (currentStatus != OrderStatus.WAITING_APPROVAL
                    && currentStatus != OrderStatus.DELIVERING
                    && currentStatus != OrderStatus.COMPLETED) {
                order.setStatus(OrderStatus.WAITING_APPROVAL);
                orderRepository.save(order);
            }

            statusLogRepository.save(OrderStatusLog.builder()
                    .order(order)
                    .fromStatus(currentStatus.name())
                    .toStatus(order.getStatus().name())
                    .changedById(operator.userId())
                    .changedByName(operator.fullName())
                    .changedByRole(operator.role())
                    .note("Tải ảnh hoa thành phẩm chờ khách duyệt"
                            + (autoApproveAfter15m ? " (thông báo tự duyệt sau " + autoApproveMinutes + " phút)" : "")
                            + (safeNote != null ? " • " + safeNote : ""))
                    .createdAt(now)
                    .build());

            sendPreviewNotificationEmailIfAvailable(order, noticeText);
        } else {
            // DELIVERY_PROOF
            if (completeOnProof && currentStatus == OrderStatus.DELIVERING) {
                order.setStatus(OrderStatus.COMPLETED);
                orderRepository.save(order);
            }
            statusLogRepository.save(OrderStatusLog.builder()
                    .order(order)
                    .fromStatus(currentStatus.name())
                    .toStatus(order.getStatus().name())
                    .changedById(operator.userId())
                    .changedByName(operator.fullName())
                    .changedByRole(operator.role())
                    .note("Tải ảnh xác nhận giao hàng" + (safeNote != null ? " • " + safeNote : ""))
                    .createdAt(now)
                    .build());
        }

        return getAdminOrderMedia(orderId);
    }

    // ==================== 5. JOB TỰ ĐỘNG DUYỆT SAU 15 PHÚT ====================

    @Scheduled(fixedDelay = 30_000L)
    @Transactional
    public void autoApproveExpiredPendingPhotos() {
        LocalDateTime now = LocalDateTime.now();
        var dueRows = jdbcTemplate.queryForList(
                """
                SELECT a.id, a.order_id
                FROM order_photo_approvals a
                WHERE a.decision = 'PENDING'
                  AND a.auto_approve_enabled = 1
                  AND a.approval_deadline_at IS NOT NULL
                  AND a.approval_deadline_at <= ?
                """,
                Timestamp.valueOf(now)
        );

        for (Map<String, Object> row : dueRows) {
            long approvalId = ((Number) row.get("id")).longValue();
            long orderId = ((Number) row.get("order_id")).longValue();

            int updated = jdbcTemplate.update(
                    """
                    UPDATE order_photo_approvals
                    SET decision = 'AUTO_APPROVED',
                        decided_by_type = 'SYSTEM_AUTO',
                        decided_by_name = 'Hệ thống tự động',
                        decided_at = ?,
                        customer_feedback = ?
                    WHERE id = ? AND decision = 'PENDING'
                    """,
                    Timestamp.valueOf(now),
                    "Tự động duyệt sau " + autoApproveMinutes + " phút không có phản hồi (đã thông báo trước cho khách).",
                    approvalId
            );
            if (updated == 0) continue;

            orderRepository.findById(orderId).ifPresent(order -> {
                if (order.getStatus() == OrderStatus.WAITING_APPROVAL) {
                    order.setStatus(OrderStatus.READY_FOR_DELIVERY);
                    orderRepository.save(order);

                    statusLogRepository.save(OrderStatusLog.builder()
                            .order(order)
                            .fromStatus(OrderStatus.WAITING_APPROVAL.name())
                            .toStatus(OrderStatus.READY_FOR_DELIVERY.name())
                            .changedByName("Hệ thống tự động")
                            .changedByRole("SYSTEM")
                            .note("Tự động duyệt ảnh thành phẩm sau " + autoApproveMinutes + " phút không có phản hồi.")
                            .createdAt(now)
                            .build());
                    log.info("Auto-approved order #{} (approvalId={})", order.getOrderCode(), approvalId);
                }
            });
        }
    }

    // ==================== HELPER: DUYỆT / YÊU CẦU SỬA ====================

    private void processApprovalDecision(
            Order order,
            Long approvalId,
            String decision,
            String feedback,
            String actorType,
            String actorName,
            Long actorUserId
    ) {
        if (order.getStatus() != OrderStatus.WAITING_APPROVAL) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn hàng hiện không ở trạng thái chờ duyệt ảnh.");
        }

        var pendingRows = jdbcTemplate.queryForList(
                """
                SELECT id FROM order_photo_approvals
                WHERE order_id = ? AND decision = 'PENDING'
                ORDER BY created_at DESC LIMIT 1
                """,
                order.getId()
        );
        if (pendingRows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Không có ảnh thành phẩm nào đang chờ duyệt.");
        }

        long activeApprovalId = ((Number) pendingRows.get(0).get("id")).longValue();
        if (approvalId != null && !approvalId.equals(activeApprovalId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ảnh này đã được cập nhật lượt mới. Vui lòng tải lại trang.");
        }

        String safeFeedback = (feedback != null && !feedback.isBlank()) ? feedback.trim() : null;
        if ("REVISION_REQUESTED".equals(decision) && (safeFeedback == null || safeFeedback.length() < 5)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng mô tả cụ thể yêu cầu chỉnh sửa (tối thiểu 5 ký tự).");
        }

        LocalDateTime now = LocalDateTime.now();
        int updated = jdbcTemplate.update(
                """
                UPDATE order_photo_approvals
                SET decision = ?,
                    customer_feedback = ?,
                    decided_by_type = ?,
                    decided_by_name = ?,
                    decided_at = ?
                WHERE id = ? AND decision = 'PENDING'
                """,
                decision, safeFeedback, actorType, actorName, Timestamp.valueOf(now), activeApprovalId
        );
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt duyệt này đã được xử lý trước đó (có thể đã tự duyệt sau 15 phút).");
        }

        OrderStatus nextStatus = "APPROVED".equals(decision)
                ? OrderStatus.READY_FOR_DELIVERY
                : OrderStatus.PREPARING;
        order.setStatus(nextStatus);
        orderRepository.save(order);

        String auditNote = "APPROVED".equals(decision)
                ? "Khách đồng ý mẫu hoa thành phẩm" + (safeFeedback != null ? " • " + safeFeedback : "")
                : "Khách yêu cầu chỉnh sửa mẫu hoa: " + safeFeedback;

        statusLogRepository.save(OrderStatusLog.builder()
                .order(order)
                .fromStatus(OrderStatus.WAITING_APPROVAL.name())
                .toStatus(nextStatus.name())
                .changedById(actorUserId)
                .changedByName(actorName)
                .changedByRole("ACCOUNT".equals(actorType) ? "CUSTOMER" : "GUEST")
                .note(auditNote)
                .createdAt(now)
                .build());
    }

    // ==================== HELPER: DỰNG DTO TRACKING ====================

    private OrderTrackingDto buildTrackingDto(Order order) {
        Long orderId = order.getId();
        OrderStatus status = order.getStatus() != null ? order.getStatus() : OrderStatus.PENDING;

        List<MediaItemDto> previews = loadMediaDtos(orderId, "FINAL_PREVIEW");
        List<MediaItemDto> proofs = loadMediaDtos(orderId, "DELIVERY_PROOF");
        List<ApprovalRecordDto> history = loadApprovalHistory(orderId);
        ApprovalRecordDto activeApproval = findActiveApproval(history);
        List<OrderStatusLog> logs = statusLogRepository.findByOrderIdOrderByCreatedAtDesc(orderId);

        List<OrderItem> rawItems = order.getItems() != null ? order.getItems() : List.of();
        List<TrackingItemDto> items = rawItems.stream().map(it -> {
            Product p = it.getProduct();
            int qty = it.getQuantity() != null ? it.getQuantity() : 1;
            BigDecimal price = readItemPrice(it);
            return TrackingItemDto.builder()
                    .id(it.getId())
                    .productId(p != null ? p.getId() : null)
                    .productName(p != null ? p.getName() : "Mẫu hoa Do Florist")
                    .thumbnailUrl(p != null ? p.getThumbnailUrl() : null)
                    .variantName(readItemVariant(it))
                    .quantity(qty)
                    .unitPrice(price)
                    .lineTotal(price.multiply(BigDecimal.valueOf(qty)))
                    .build();
        }).toList();

        boolean hasAnyPreview = !previews.isEmpty() || !history.isEmpty() || Boolean.TRUE.equals(order.getRequirePhotoPreview());
        List<TimelineStepDto> timeline = buildTimeline(order, status, hasAnyPreview, logs);

        BigDecimal finalAmt = (order.getFinalAmount() != null && order.getFinalAmount().compareTo(BigDecimal.ZERO) > 0)
                ? order.getFinalAmount()
                : (order.getTotalAmount() != null ? order.getTotalAmount() : BigDecimal.ZERO);

        boolean canRespond = status == OrderStatus.WAITING_APPROVAL && activeApproval != null && "PENDING".equals(activeApproval.getDecision());

        return OrderTrackingDto.builder()
                .id(order.getId())
                .orderCode(order.getOrderCode())
                .status(status.name())
                .statusLabel(toStatusLabel(status))
                .senderName(order.getSenderName())
                .senderPhoneMasked(maskPhone(order.getSenderPhone()))
                .receiverName(order.getReceiverName())
                .receiverPhone(order.getReceiverPhone())
                .shippingAddress(order.getShippingAddress())
                .isAnonymous(Boolean.TRUE.equals(order.getIsAnonymous()))
                .cardMessage(order.getCardMessage())
                .bannerMessage(order.getBannerMessage())
                .createdAt(order.getCreatedAt())
                .deliveryTime(order.getDeliveryTime())
                .finalAmount(finalAmt)
                .paymentMethod(order.getPaymentMethod() != null ? order.getPaymentMethod().name() : "COD")
                .paymentStatus(order.getPaymentStatus() != null ? order.getPaymentStatus().name() : "UNPAID")
                .requirePhotoPreview(Boolean.TRUE.equals(order.getRequirePhotoPreview()))
                .canRespondApproval(canRespond)
                .activeApproval(activeApproval)
                .timeline(timeline)
                .items(items)
                .previewPhotos(previews)
                .deliveryProofPhotos(proofs)
                .approvalHistory(history)
                .serverTime(LocalDateTime.now())
                .build();
    }

    private List<TimelineStepDto> buildTimeline(
            Order order,
            OrderStatus status,
            boolean hasPhotoStep,
            List<OrderStatusLog> logs
    ) {
        int currentRank = switch (status) {
            case PENDING, CONFIRMED -> 0;
            case PREPARING -> 1;
            case WAITING_APPROVAL -> 2;
            case READY_FOR_DELIVERY, DELIVERING -> 3;
            case COMPLETED -> 4;
            case CANCELLED -> -1;
        };

        LocalDateTime arrangingAt = findLogTime(logs, "PREPARING");
        LocalDateTime approvalAt = findLogTime(logs, "WAITING_APPROVAL");
        LocalDateTime deliveringAt = findLogTime(logs, "DELIVERING", "READY_FOR_DELIVERY");
        LocalDateTime completedAt = findLogTime(logs, "COMPLETED");

        return List.of(
                TimelineStepDto.builder()
                        .key("RECEIVED").label("Đã nhận đơn")
                        .state(currentRank == -1 ? "DONE" : (currentRank > 0 ? "DONE" : "CURRENT"))
                        .timestamp(order.getCreatedAt())
                        .build(),
                TimelineStepDto.builder()
                        .key("ARRANGING").label("Đang cắm hoa")
                        .state(currentRank == -1 ? (arrangingAt != null ? "DONE" : "SKIPPED")
                                : (currentRank > 1 ? "DONE" : currentRank == 1 ? "CURRENT" : "UPCOMING"))
                        .timestamp(arrangingAt)
                        .build(),
                TimelineStepDto.builder()
                        .key("PHOTO_APPROVAL").label("Chờ duyệt ảnh")
                        .state(currentRank == -1 ? (approvalAt != null ? "DONE" : "SKIPPED")
                                : (currentRank == 2 ? "CURRENT"
                                : currentRank > 2 ? (hasPhotoStep ? "DONE" : "SKIPPED")
                                : (hasPhotoStep ? "UPCOMING" : "SKIPPED")))
                        .timestamp(approvalAt)
                        .build(),
                TimelineStepDto.builder()
                        .key("DELIVERING").label("Đang giao")
                        .state(currentRank == -1 ? (deliveringAt != null ? "DONE" : "SKIPPED")
                                : (currentRank > 3 ? "DONE" : currentRank == 3 ? "CURRENT" : "UPCOMING"))
                        .timestamp(deliveringAt)
                        .build(),
                TimelineStepDto.builder()
                        .key("COMPLETED").label("Hoàn tất")
                        .state(currentRank == 4 ? "DONE" : (currentRank == -1 ? "SKIPPED" : "UPCOMING"))
                        .timestamp(completedAt)
                        .build()
        );
    }

    private AccountOrderSummaryDto toAccountSummary(Order o, boolean waitingApproval, boolean hasProof) {
        OrderStatus st = o.getStatus() != null ? o.getStatus() : OrderStatus.PENDING;
        List<OrderItem> items = o.getItems() != null ? o.getItems() : List.of();
        int totalQty = items.stream().mapToInt(it -> it.getQuantity() != null ? it.getQuantity() : 1).sum();
        String summary = items.stream()
                .map(it -> (it.getProduct() != null ? it.getProduct().getName() : "Mẫu hoa") + " x" + (it.getQuantity() != null ? it.getQuantity() : 1))
                .collect(Collectors.joining(", "));
        String thumb = items.stream()
                .map(it -> it.getProduct() != null ? it.getProduct().getThumbnailUrl() : null)
                .filter(Objects::nonNull)
                .findFirst().orElse(null);

        BigDecimal finalAmt = (o.getFinalAmount() != null && o.getFinalAmount().compareTo(BigDecimal.ZERO) > 0)
                ? o.getFinalAmount()
                : (o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO);

        return AccountOrderSummaryDto.builder()
                .id(o.getId())
                .orderCode(o.getOrderCode())
                .status(st.name())
                .statusLabel(toStatusLabel(st))
                .receiverName(o.getReceiverName())
                .receiverPhone(o.getReceiverPhone())
                .createdAt(o.getCreatedAt())
                .deliveryTime(o.getDeliveryTime())
                .finalAmount(finalAmt)
                .itemCount(totalQty)
                .itemsSummary(summary.isBlank() ? "Đơn hoa Do Florist" : summary)
                .waitingMyApproval(waitingApproval && st == OrderStatus.WAITING_APPROVAL)
                .hasDeliveryProof(hasProof)
                .thumbnailUrl(thumb)
                .build();
    }

    private List<MediaItemDto> loadMediaDtos(Long orderId, String mediaType) {
        return jdbcTemplate.query(
                """
                SELECT id, media_type, note, uploaded_by_name, is_active, created_at
                FROM order_media
                WHERE order_id = ? AND media_type = ?
                ORDER BY created_at DESC
                """,
                (rs, rowNum) -> {
                    long mediaId = rs.getLong("id");
                    OrderMediaStorageService.SignedMediaLink link = mediaStorageService.createSignedLink(mediaId, orderId);
                    Timestamp ts = rs.getTimestamp("created_at");
                    return MediaItemDto.builder()
                            .id(mediaId)
                            .mediaType(rs.getString("media_type"))
                            .signedUrl(link.url())
                            .expiresAt(link.expiresAt())
                            .note(rs.getString("note"))
                            .uploadedByName(rs.getString("uploaded_by_name"))
                            .active(rs.getInt("is_active") == 1)
                            .createdAt(ts != null ? ts.toLocalDateTime() : null)
                            .build();
                },
                orderId, mediaType
        );
    }

    private List<ApprovalRecordDto> loadApprovalHistory(Long orderId) {
        return jdbcTemplate.query(
                """
                SELECT id, media_id, decision, customer_feedback, decided_by_type, decided_by_name,
                       decided_at, auto_approve_enabled, notice_text, approval_deadline_at, created_at
                FROM order_photo_approvals
                WHERE order_id = ?
                ORDER BY created_at DESC
                """,
                (rs, rowNum) -> ApprovalRecordDto.builder()
                        .id(rs.getLong("id"))
                        .mediaId(rs.getLong("media_id"))
                        .decision(rs.getString("decision"))
                        .customerFeedback(rs.getString("customer_feedback"))
                        .decidedByType(rs.getString("decided_by_type"))
                        .decidedByName(rs.getString("decided_by_name"))
                        .decidedAt(toLocal(rs.getTimestamp("decided_at")))
                        .autoApproveEnabled(rs.getInt("auto_approve_enabled") == 1)
                        .noticeText(rs.getString("notice_text"))
                        .approvalDeadlineAt(toLocal(rs.getTimestamp("approval_deadline_at")))
                        .createdAt(toLocal(rs.getTimestamp("created_at")))
                        .build(),
                orderId
        );
    }

    private ApprovalRecordDto findActiveApproval(List<ApprovalRecordDto> history) {
        return history.stream()
                .filter(h -> "PENDING".equals(h.getDecision()))
                .findFirst()
                .orElse(history.isEmpty() ? null : history.get(0));
    }

    // ==================== HELPER: PHÂN QUYỀN & CHỐNG TRUY CẬP TRÁI PHÉP ====================

    private Order verifyGuestOrder(String orderCodeRaw, String phoneRaw) {
        String code = normalizeOrderCode(orderCodeRaw);
        String phone = normalizePhone(phoneRaw);
        if (code.isBlank() || phone.length() < 9) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập đầy đủ mã đơn hàng và số điện thoại đặt hàng.");
        }

        List<Long> matchedIds = jdbcTemplate.query(
                """
                SELECT id FROM orders
                WHERE UPPER(TRIM(LEADING '#' FROM REPLACE(TRIM(order_code), ' ', ''))) = ?
                """,
                (rs, rowNum) -> rs.getLong(1),
                code
        );

        for (Long orderId : matchedIds) {
            Order candidate = orderRepository.findById(orderId).orElse(null);
            if (candidate == null) continue;

            String orderSenderPhone = normalizePhone(candidate.getSenderPhone());
            boolean phoneMatch = !orderSenderPhone.isBlank() && MessageDigest.isEqual(
                    orderSenderPhone.getBytes(StandardCharsets.UTF_8),
                    phone.getBytes(StandardCharsets.UTF_8)
            );
            if (phoneMatch) {
                return candidate;
            }
        }

        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng hoặc số điện thoại không khớp.");
    }

    private void assertOwnedByUser(Order order, User user) {
        String userPhone = normalizePhone(readOptionalString(user, "getPhone", "getPhoneNumber"));
        String userEmail = user.getEmail() != null ? user.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        Long orderUserId = loadOptionalLongColumnForOrder(order.getId(), "user_id");
        String orderEmail = loadOptionalEmailForOrder(order.getId());

        if (!isOwnedByUser(order, user.getId(), userEmail, userPhone, orderUserId, orderEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem hoặc duyệt ảnh đơn hàng này.");
        }
    }

    private boolean isOwnedByUser(Order o, Long userId, String userEmail, String userPhone, Long orderUserId, String orderEmail) {
        if (orderUserId != null && userId != null) {
            return orderUserId.equals(userId);
        }
        if (orderEmail != null && !orderEmail.isBlank() && !userEmail.isBlank()
                && orderEmail.trim().equalsIgnoreCase(userEmail)) {
            return true;
        }
        String senderPhone = normalizePhone(o.getSenderPhone());
        return !userPhone.isBlank() && !senderPhone.isBlank() && senderPhone.equals(userPhone);
    }

    private Set<String> getOrderColumns() {
        Set<String> cols = cachedOrderColumns;
        if (cols != null) return cols;
        synchronized (this) {
            if (cachedOrderColumns != null) return cachedOrderColumns;
            Set<String> discovered = new HashSet<>();
            DataSource ds = jdbcTemplate.getDataSource();
            if (ds != null) {
                try (Connection con = ds.getConnection();
                     ResultSet rs = con.getMetaData().getColumns(con.getCatalog(), null, "orders", null)) {
                    while (rs.next()) {
                        discovered.add(rs.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
                    }
                } catch (Exception e) {
                    log.warn("Could not inspect orders table columns: {}", e.getMessage());
                }
            }
            if (!discovered.isEmpty()) {
                cachedOrderColumns = discovered;
            }
            return discovered;
        }
    }

    private String resolveUserPhoneColumn() {
        if (userPhoneColumnResolved) return cachedUserPhoneColumn;
        synchronized (this) {
            if (userPhoneColumnResolved) return cachedUserPhoneColumn;
            String found = null;
            DataSource ds = jdbcTemplate.getDataSource();
            if (ds != null) {
                try (Connection con = ds.getConnection();
                     ResultSet rs = con.getMetaData().getColumns(con.getCatalog(), null, "users", null)) {
                    Set<String> cols = new HashSet<>();
                    while (rs.next()) {
                        cols.add(rs.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
                    }
                    for (String candidate : List.of("phone", "phone_number", "mobile")) {
                        if (cols.contains(candidate)) {
                            found = candidate;
                            break;
                        }
                    }
                } catch (Exception e) {
                    log.warn("Could not inspect users table columns: {}", e.getMessage());
                }
            }
            cachedUserPhoneColumn = found;
            userPhoneColumnResolved = true;
            return found;
        }
    }

    private Map<Long, Long> loadOptionalColumnLongMap(String colName) {
        if (!getOrderColumns().contains(colName.toLowerCase(Locale.ROOT))) return Map.of();
        Map<Long, Long> map = new HashMap<>();
        jdbcTemplate.query("SELECT id, " + colName + " FROM orders WHERE " + colName + " IS NOT NULL", rs -> {
            map.put(rs.getLong(1), rs.getLong(2));
        });
        return map;
    }

    private Long loadOptionalLongColumnForOrder(Long orderId, String colName) {
        if (!getOrderColumns().contains(colName.toLowerCase(Locale.ROOT))) return null;
        List<Long> res = jdbcTemplate.query(
                "SELECT " + colName + " FROM orders WHERE id = ? LIMIT 1",
                (rs, rowNum) -> rs.getObject(1) != null ? rs.getLong(1) : null,
                orderId
        );
        return res.isEmpty() ? null : res.get(0);
    }

    private Map<Long, String> loadOptionalEmailMap() {
        String col = getOrderColumns().contains("buyer_email") ? "buyer_email"
                : getOrderColumns().contains("sender_email") ? "sender_email" : null;
        if (col == null) return Map.of();
        Map<Long, String> map = new HashMap<>();
        jdbcTemplate.query("SELECT id, " + col + " FROM orders WHERE " + col + " IS NOT NULL", rs -> {
            map.put(rs.getLong(1), rs.getString(2));
        });
        return map;
    }

    private String loadOptionalEmailForOrder(Long orderId) {
        String col = getOrderColumns().contains("buyer_email") ? "buyer_email"
                : getOrderColumns().contains("sender_email") ? "sender_email" : null;
        if (col == null) return null;
        List<String> res = jdbcTemplate.query(
                "SELECT " + col + " FROM orders WHERE id = ? LIMIT 1",
                (rs, rowNum) -> rs.getString(1),
                orderId
        );
        return res.isEmpty() ? null : res.get(0);
    }

    private Set<Long> loadOrderIdsWithPendingApproval() {
        return new HashSet<>(jdbcTemplate.queryForList(
                "SELECT DISTINCT order_id FROM order_photo_approvals WHERE decision = 'PENDING'", Long.class));
    }

    private Set<Long> loadOrderIdsWithMediaType(String mediaType) {
        return new HashSet<>(jdbcTemplate.queryForList(
                "SELECT DISTINCT order_id FROM order_media WHERE media_type = ?", Long.class, mediaType));
    }

    private void sendPreviewNotificationEmailIfAvailable(Order order, String noticeText) {
        if (mailSender == null) return;
        String email = loadOptionalEmailForOrder(order.getId());
        if (email == null || email.isBlank()) return;
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setTo(email.trim());
            msg.setSubject("[Do Florist] Ảnh hoa thành phẩm đơn #" + order.getOrderCode() + " đã sẵn sàng để duyệt");
            msg.setText("Xin chào " + (order.getSenderName() != null ? order.getSenderName() : "Quý khách") + ",\n\n"
                    + "Xưởng Do Florist vừa tải ảnh hoa thực tế cho đơn #" + order.getOrderCode() + ".\n"
                    + "Vui lòng đăng nhập mục Đơn hàng của tôi hoặc vào mục Tra cứu đơn hàng (nhập Mã đơn + SĐT đặt hàng) để xem ảnh và chọn Đồng ý giao hoặc Yêu cầu chỉnh sửa.\n\n"
                    + noticeText + "\n\nTrân trọng,\nDo Florist");
            mailSender.send(msg);
        } catch (Exception e) {
            log.warn("Không gửi được email báo duyệt ảnh cho đơn {}: {}", order.getOrderCode(), e.getMessage());
        }
    }

    // ==================== SMALL HELPERS ====================

    private User getAuthenticatedUser() {
        return resolveAuthenticatedUser("Vui lòng đăng nhập để xem đơn hàng của bạn.")
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản."));
    }

    private record OperatorInfo(Long userId, String fullName, String role) {}

    private OperatorInfo getCurrentOperator() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return new OperatorInfo(null, "Hệ thống", "ADMIN");
        String role = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring(5))
                .findFirst().orElse("FLORIST");
        return resolveAuthenticatedUser("Vui lòng đăng nhập.")
                .map(u -> new OperatorInfo(u.getId(), u.getFullName(), u.getRole().name()))
                .orElse(new OperatorInfo(null, auth.getName(), role));
    }

    private Optional<User> resolveAuthenticatedUser(String missingAuthMessage) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, missingAuthMessage);
        }

        Object principal = auth.getPrincipal();
        if (principal instanceof User principalUser && principalUser.getId() != null) {
            return userRepository.findById(principalUser.getId());
        }

        if (principal instanceof Number idNumber) {
            return userRepository.findById(idNumber.longValue());
        }

        String lookup = (principal instanceof UserDetails ud ? ud.getUsername() : auth.getName());
        lookup = lookup != null ? lookup.trim() : "";
        if (lookup.isEmpty()) return Optional.empty();

        Optional<User> byEmail = userRepository.findByEmail(lookup);
        if (byEmail.isPresent()) return byEmail;

        String lowerLookup = lookup.toLowerCase(Locale.ROOT);
        if (!lowerLookup.equals(lookup)) {
            Optional<User> byLowerEmail = userRepository.findByEmail(lowerLookup);
            if (byLowerEmail.isPresent()) return byLowerEmail;
        }

        if (lookup.matches("[1-9]\\d*")) {
            try {
                Optional<User> byId = userRepository.findById(Long.parseLong(lookup));
                if (byId.isPresent()) return byId;
            } catch (NumberFormatException ignored) {}
        }

        String normalizedPhone = normalizePhone(lookup);
        String phoneCol = resolveUserPhoneColumn();
        try {
            String sql = (phoneCol != null && !normalizedPhone.isBlank())
                    ? "SELECT id FROM users WHERE LOWER(email) = LOWER(?) OR REPLACE(REPLACE(" + phoneCol + ", ' ', ''), '-', '') = ? LIMIT 1"
                    : "SELECT id FROM users WHERE LOWER(email) = LOWER(?) LIMIT 1";
            List<Long> ids = (phoneCol != null && !normalizedPhone.isBlank())
                    ? jdbcTemplate.query(sql, (rs, rowNum) -> rs.getLong(1), lookup, normalizedPhone)
                    : jdbcTemplate.query(sql, (rs, rowNum) -> rs.getLong(1), lookup);
            if (!ids.isEmpty()) {
                return userRepository.findById(ids.get(0));
            }
        } catch (Exception e) {
            log.warn("Không tra được user theo email/phone với lookup='{}': {}", lookup, e.getMessage());
        }

        log.warn("Không map được user từ SecurityContext | principalClass={} | authName={}",
                principal != null ? principal.getClass().getName() : "null",
                auth.getName());
        return Optional.empty();
    }

    private LocalDateTime findLogTime(List<OrderStatusLog> logs, String... targetStatuses) {
        Set<String> set = Set.of(targetStatuses);
        return logs.stream()
                .filter(l -> set.contains(l.getToStatus()))
                .map(OrderStatusLog::getCreatedAt)
                .filter(Objects::nonNull)
                .min(LocalDateTime::compareTo)
                .orElse(null);
    }

    private String toStatusLabel(OrderStatus s) {
        return switch (s) {
            case PENDING -> "Đã nhận đơn (Chờ xác nhận)";
            case CONFIRMED -> "Đã nhận đơn (Đã xác nhận)";
            case PREPARING -> "Đang cắm hoa";
            case WAITING_APPROVAL -> "Chờ duyệt ảnh";
            case READY_FOR_DELIVERY -> "Chờ bàn giao vận chuyển";
            case DELIVERING -> "Đang giao";
            case COMPLETED -> "Hoàn tất";
            case CANCELLED -> "Đã hủy";
        };
    }

    private String normalizeOrderCode(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[\\s\\u00A0\\u200B]+", "")
                .replaceFirst("^#+", "")
                .toUpperCase(Locale.ROOT);
    }

    private String normalizePhone(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replaceAll("[\\s\\u00A0\\u200B.\\-()]", "");
        if (cleaned.startsWith("+84")) {
            String rest = cleaned.substring(3);
            return rest.startsWith("0") ? rest : "0" + rest;
        }
        if (cleaned.startsWith("84") && (cleaned.length() == 11 || cleaned.length() == 12)) {
            String rest = cleaned.substring(2);
            return rest.startsWith("0") ? rest : "0" + rest;
        }
        return cleaned;
    }

    private String maskPhone(String raw) {
        String p = normalizePhone(raw);
        if (p.length() < 7) return p;
        return p.substring(0, 3) + "****" + p.substring(p.length() - 3);
    }

    private boolean contains(String source, String kw) {
        return source != null && source.toLowerCase(Locale.ROOT).contains(kw);
    }

    private LocalDateTime toLocal(Timestamp ts) {
        return ts != null ? ts.toLocalDateTime() : null;
    }

    private BigDecimal readItemPrice(OrderItem item) {
        for (String getter : new String[]{"getPriceAtPurchase", "getPrice", "getUnitPrice"}) {
            try {
                Method m = item.getClass().getMethod(getter);
                Object val = m.invoke(item);
                if (val instanceof BigDecimal bd) return bd;
            } catch (Exception ignored) {}
        }
        return BigDecimal.ZERO;
    }

    private String readItemVariant(OrderItem item) {
        try {
            Method m = item.getClass().getMethod("getVariantName");
            Object val = m.invoke(item);
            if (val != null) return val.toString();
        } catch (Exception ignored) {}
        return "Tiêu chuẩn";
    }

    private String readOptionalString(Object target, String... getters) {
        for (String g : getters) {
            try {
                Method m = target.getClass().getMethod(g);
                Object val = m.invoke(target);
                if (val != null) return val.toString();
            } catch (Exception ignored) {}
        }
        return "";
    }
}