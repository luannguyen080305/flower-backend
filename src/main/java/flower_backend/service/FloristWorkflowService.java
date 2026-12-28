package flower_backend.service;

import flower_backend.dto.FloristWorkflowDtos.*;
import flower_backend.entity.*;
import flower_backend.entity.Order.OrderStatus;
import flower_backend.entity.OrderPreview.PreviewStatus;
import flower_backend.repository.OrderPreviewRepository;
import flower_backend.repository.OrderRepository;
import flower_backend.repository.OrderStatusLogRepository;
import flower_backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FloristWorkflowService {

    private static final int AUTO_APPROVE_MINUTES = 15;
    private static final Set<OrderStatus> WORKSHOP_STATUSES = Set.of(
            OrderStatus.CONFIRMED,
            OrderStatus.PREPARING,
            OrderStatus.WAITING_APPROVAL,
            OrderStatus.READY_FOR_DELIVERY
    );

    private final OrderRepository orderRepository;
    private final OrderPreviewRepository previewRepository;
    private final OrderStatusLogRepository statusLogRepository;
    private final UserRepository userRepository;
    private final ImageCompressionService imageCompressionService;

    public List<FloristTaskDto> getWorkshopTasks(String statusFilter, Long floristIdFilter) {
        User currentUser = getCurrentUserOrThrow();
        List<Order> allOrders = orderRepository.findAll();

        return allOrders.stream()
                .filter(o -> o.getStatus() != null && WORKSHOP_STATUSES.contains(o.getStatus()))
                .filter(o -> statusFilter == null || statusFilter.isBlank() || "ALL".equalsIgnoreCase(statusFilter)
                        || statusFilter.equalsIgnoreCase(o.getStatus().name()))
                .filter(o -> floristIdFilter == null
                        || (o.getAssignedFlorist() != null && Objects.equals(o.getAssignedFlorist().getId(), floristIdFilter)))
                .map(o -> toTaskDto(o, currentUser))
                .sorted(Comparator.comparingLong(FloristTaskDto::getSlaRemainingMinutes))
                .toList();
    }

    public List<FloristStaffDto> getFloristStaffList() {
        List<Order> activeOrders = orderRepository.findAll().stream()
                .filter(o -> o.getStatus() == OrderStatus.CONFIRMED || o.getStatus() == OrderStatus.PREPARING)
                .toList();

        return userRepository.findAll().stream()
                .filter(u -> u.getRole() != null && ("FLORIST".equals(u.getRole().name()) || "ADMIN".equals(u.getRole().name())))
                .map(u -> {
                    long count = activeOrders.stream()
                            .filter(o -> o.getAssignedFlorist() != null && Objects.equals(o.getAssignedFlorist().getId(), u.getId()))
                            .count();
                    return FloristStaffDto.builder()
                            .id(u.getId())
                            .fullName(u.getFullName())
                            .email(u.getEmail())
                            .role(u.getRole().name())
                            .activeTaskCount(count)
                            .build();
                })
                .toList();
    }

    @Transactional
    public FloristTaskDto assignFlorist(Long orderId, Long floristId) {
        User operator = getCurrentUserOrThrow();
        Order order = getOrderOrThrow(orderId);

        boolean isAdmin = "ADMIN".equals(operator.getRole().name());
        if (!isAdmin && !Objects.equals(operator.getId(), floristId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Florist chỉ có thể tự nhận việc cho chính mình.");
        }

        User florist = userRepository.findById(floristId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy nhân sự."));

        order.setAssignedFlorist(florist);
        if (order.getApprovalToken() == null || order.getApprovalToken().isBlank()) {
            order.setApprovalToken(UUID.randomUUID().toString().replace("-", ""));
        }
        orderRepository.save(order);

        saveLog(order, order.getStatus().name(), order.getStatus().name(), operator,
                "Phân công thợ cắm hoa: " + florist.getFullName());

        return toTaskDto(order, operator);
    }

    @Transactional
    public FloristTaskDto startPreparing(Long orderId) {
        User operator = getCurrentUserOrThrow();
        Order order = getOrderOrThrow(orderId);
        verifyWorkPermission(order, operator);

        if (order.getAssignedFlorist() == null) {
            order.setAssignedFlorist(operator);
        }
        if (order.getApprovalToken() == null || order.getApprovalToken().isBlank()) {
            order.setApprovalToken(UUID.randomUUID().toString().replace("-", ""));
        }

        String oldStatus = order.getStatus().name();
        order.setStatus(OrderStatus.PREPARING);
        orderRepository.save(order);

        saveLog(order, oldStatus, OrderStatus.PREPARING.name(), operator,
                "Bắt đầu thực hiện cắm hoa tại xưởng");

        return toTaskDto(order, operator);
    }

    @Transactional
    public FloristTaskDto uploadFinishedPhoto(Long orderId, MultipartFile file) {
        User operator = getCurrentUserOrThrow();
        Order order = getOrderOrThrow(orderId);
        verifyWorkPermission(order, operator);

        if (order.getAssignedFlorist() == null) {
            order.setAssignedFlorist(operator);
        }
        if (order.getApprovalToken() == null || order.getApprovalToken().isBlank()) {
            order.setApprovalToken(UUID.randomUUID().toString().replace("-", ""));
        }

        // Kiểm tra & nén ảnh thành phẩm
        String savedImageUrl = imageCompressionService.validateCompressAndSave(file, order.getOrderCode());

        List<OrderPreview> existingPreviews = previewRepository.findByOrderIdOrderByVersionNumberDesc(orderId);
        int nextVersion = existingPreviews.isEmpty() ? 1 : existingPreviews.get(0).getVersionNumber() + 1;

        OrderPreview preview = OrderPreview.builder()
                .order(order)
                .imageUrl(savedImageUrl)
                .versionNumber(nextVersion)
                .status(PreviewStatus.PENDING)
                .uploadedById(operator.getId())
                .uploadedByName(operator.getFullName())
                .createdAt(LocalDateTime.now())
                .build();
        previewRepository.save(preview);

        String oldStatus = order.getStatus().name();
        OrderStatus nextOrderStatus = Boolean.TRUE.equals(order.getRequirePhotoPreview())
                ? OrderStatus.WAITING_APPROVAL
                : OrderStatus.READY_FOR_DELIVERY;

        if (!Boolean.TRUE.equals(order.getRequirePhotoPreview())) {
            preview.setStatus(PreviewStatus.APPROVED);
            preview.setReviewedAt(LocalDateTime.now());
            previewRepository.save(preview);
        }

        order.setStatus(nextOrderStatus);
        orderRepository.save(order);

        saveLog(order, oldStatus, nextOrderStatus.name(), operator,
                "Tải ảnh thành phẩm (Lần " + nextVersion + ") và tạo link gửi khách duyệt");

        return toTaskDto(order, operator);
    }

    // ==================== LUỒNG KHÁCH HÀNG DUYỆT ẢNH CÔNG KHAI ====================

    public PublicOrderPreviewDto getPublicPreview(String token) {
        Order order = orderRepository.findAll().stream()
                .filter(o -> token.equals(o.getApprovalToken()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Link duyệt ảnh không tồn tại hoặc đã hết hạn."));

        List<OrderPreview> previews = previewRepository.findByOrderIdOrderByVersionNumberDesc(order.getId());
        PreviewHistoryDto latest = previews.isEmpty() ? null : toPreviewDto(previews.get(0));
        LocalDateTime autoApproveAt = (latest != null && "PENDING".equals(latest.getStatus()))
                ? latest.getCreatedAt().plusMinutes(AUTO_APPROVE_MINUTES)
                : null;

        Product firstProduct = getFirstProduct(order);
        return PublicOrderPreviewDto.builder()
                .orderCode(order.getOrderCode())
                .receiverName(order.getReceiverName())
                .deliveryTime(order.getDeliveryTime())
                .cardMessage(order.getCardMessage())
                .bannerMessage(order.getBannerMessage())
                .sampleProductName(firstProduct != null ? firstProduct.getName() : "Bó hoa thiết kế")
                .sampleImageUrl(firstProduct != null ? firstProduct.getThumbnailUrl() : null)
                .itemsSummary(buildItemsSummary(order))
                .orderStatus(order.getStatus().name())
                .latestPreview(latest)
                .autoApproveAt(autoApproveAt)
                .build();
    }

    @Transactional
    public PublicOrderPreviewDto submitCustomerReview(String token, CustomerReviewRequest req) {
        Order order = orderRepository.findAll().stream()
                .filter(o -> token.equals(o.getApprovalToken()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Link duyệt ảnh không hợp lệ."));

        List<OrderPreview> previews = previewRepository.findByOrderIdOrderByVersionNumberDesc(order.getId());
        if (previews.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đơn hàng chưa có ảnh thành phẩm để duyệt.");
        }

        OrderPreview latest = previews.get(0);
        if (latest.getStatus() != PreviewStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phiên bản ảnh này đã được xử lý trước đó.");
        }

        if (req.isApproved()) {
            latest.setStatus(PreviewStatus.APPROVED);
            latest.setCustomerFeedback(req.getFeedback() != null ? req.getFeedback().trim() : "Khách hàng đã đồng ý mẫu hoa.");
            latest.setReviewedAt(LocalDateTime.now());
            previewRepository.save(latest);

            String oldSt = order.getStatus().name();
            order.setStatus(OrderStatus.READY_FOR_DELIVERY);
            orderRepository.save(order);

            statusLogRepository.save(OrderStatusLog.builder()
                    .order(order)
                    .fromStatus(oldSt)
                    .toStatus(OrderStatus.READY_FOR_DELIVERY.name())
                    .changedByName("Khách hàng (" + order.getSenderName() + ")")
                    .changedByRole("CUSTOMER")
                    .note("Khách duyệt ảnh thành phẩm Lần " + latest.getVersionNumber() + " -> Sẵn sàng giao")
                    .createdAt(LocalDateTime.now())
                    .build());
        } else {
            if (req.getFeedback() == null || req.getFeedback().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập nội dung cần chỉnh sửa để Florist điều chỉnh.");
            }
            latest.setStatus(PreviewStatus.REVISION_REQUESTED);
            latest.setCustomerFeedback(req.getFeedback().trim());
            latest.setReviewedAt(LocalDateTime.now());
            previewRepository.save(latest);

            String oldSt = order.getStatus().name();
            order.setStatus(OrderStatus.PREPARING);
            orderRepository.save(order);

            statusLogRepository.save(OrderStatusLog.builder()
                    .order(order)
                    .fromStatus(oldSt)
                    .toStatus(OrderStatus.PREPARING.name())
                    .changedByName("Khách hàng (" + order.getSenderName() + ")")
                    .changedByRole("CUSTOMER")
                    .note("Khách yêu cầu chỉnh sửa ảnh Lần " + latest.getVersionNumber() + ": " + req.getFeedback().trim())
                    .createdAt(LocalDateTime.now())
                    .build());
        }

        return getPublicPreview(token);
    }

    // ==================== TỰ ĐỘNG DUYỆT SAU 15 PHÚT ====================

    @Scheduled(fixedRate = 60000) // Chạy mỗi 1 phút
    @Transactional
    public void autoApproveExpiredPreviews() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(AUTO_APPROVE_MINUTES);

        List<Order> waitingOrders = orderRepository.findAll().stream()
                .filter(o -> o.getStatus() == OrderStatus.WAITING_APPROVAL)
                .filter(o -> Boolean.TRUE.equals(o.getRequirePhotoPreview()))
                .toList();

        for (Order order : waitingOrders) {
            List<OrderPreview> previews = previewRepository.findByOrderIdOrderByVersionNumberDesc(order.getId());
            if (previews.isEmpty()) continue;

            OrderPreview latest = previews.get(0);
            if (latest.getStatus() == PreviewStatus.PENDING && latest.getCreatedAt().isBefore(cutoff)) {
                latest.setStatus(PreviewStatus.AUTO_APPROVED);
                latest.setCustomerFeedback("Tự động duyệt sau 15 phút không phát sinh yêu cầu chỉnh sửa.");
                latest.setReviewedAt(LocalDateTime.now());
                previewRepository.save(latest);

                order.setStatus(OrderStatus.READY_FOR_DELIVERY);
                orderRepository.save(order);

                statusLogRepository.save(OrderStatusLog.builder()
                        .order(order)
                        .fromStatus(OrderStatus.WAITING_APPROVAL.name())
                        .toStatus(OrderStatus.READY_FOR_DELIVERY.name())
                        .changedByName("Hệ thống SLA")
                        .changedByRole("SYSTEM")
                        .note("Tự động duyệt ảnh Lần " + latest.getVersionNumber() + " sau 15 phút để đảm bảo tiến độ giao hoa")
                        .createdAt(LocalDateTime.now())
                        .build());
            }
        }
    }

    // ==================== HELPERS & BẢO MẬT PHÂN QUYỀN ====================

    private void verifyWorkPermission(Order order, User operator) {
        boolean isAdmin = "ADMIN".equals(operator.getRole().name());
        if (isAdmin) return;

        // Nếu đơn đã phân công cho Florist khác thì chặn thao tác
        if (order.getAssignedFlorist() != null
                && !Objects.equals(order.getAssignedFlorist().getId(), operator.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Đơn hàng này đang được giao cho " + order.getAssignedFlorist().getFullName() + " phụ trách."
            );
        }
    }

//    private User getCurrentUserOrThrow() {
//        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
//        if (auth == null || !auth.isAuthenticated()) {
//            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập.");
//        }
//        return userRepository.findByEmail(auth.getName())
//                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản."));
//    }
private User getCurrentUserOrThrow() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated()) {
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập.");
    }
    if (auth.getPrincipal() instanceof User u) {
        return u;
    }
    return userRepository.findByEmail(auth.getName())
            .orElseGet(() -> userRepository.findAll().stream()
                    .filter(u -> u.getRole() != null && "ADMIN".equals(u.getRole().name()))
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy thông tin tài khoản.")));
}

    private Order getOrderOrThrow(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + id));
    }

    private void saveLog(Order order, String fromSt, String toSt, User operator, String note) {
        statusLogRepository.save(OrderStatusLog.builder()
                .order(order)
                .fromStatus(fromSt)
                .toStatus(toSt)
                .changedById(operator.getId())
                .changedByName(operator.getFullName())
                .changedByRole(operator.getRole().name())
                .note(note)
                .createdAt(LocalDateTime.now())
                .build());
    }

    private FloristTaskDto toTaskDto(Order o, User currentUser) {
        List<OrderPreview> previews = previewRepository.findByOrderIdOrderByVersionNumberDesc(o.getId());
        List<PreviewHistoryDto> historyDtos = previews.stream().map(this::toPreviewDto).toList();
        PreviewHistoryDto latest = historyDtos.isEmpty() ? null : historyDtos.get(0);

        LocalDateTime autoApproveAt = (o.getStatus() == OrderStatus.WAITING_APPROVAL
                && latest != null && "PENDING".equals(latest.getStatus()))
                ? latest.getCreatedAt().plusMinutes(AUTO_APPROVE_MINUTES)
                : null;

        long remainingMins = o.getDeliveryTime() != null
                ? Duration.between(LocalDateTime.now(), o.getDeliveryTime()).toMinutes()
                : 999L;

        Product firstProduct = getFirstProduct(o);
        boolean isAdmin = "ADMIN".equals(currentUser.getRole().name());
        boolean canEdit = isAdmin
                || o.getAssignedFlorist() == null
                || Objects.equals(o.getAssignedFlorist().getId(), currentUser.getId());

        return FloristTaskDto.builder()
                .orderId(o.getId())
                .orderCode(o.getOrderCode())
                .status(o.getStatus().name())
                .receiverName(o.getReceiverName())
                .receiverPhone(o.getReceiverPhone())
                .deliveryTime(o.getDeliveryTime())
                .slaRemainingMinutes(remainingMins)
                .requirePhotoPreview(Boolean.TRUE.equals(o.getRequirePhotoPreview()))
                .cardMessage(o.getCardMessage())
                .bannerMessage(o.getBannerMessage())
                .approvalToken(o.getApprovalToken())
                .sampleProductName(firstProduct != null ? firstProduct.getName() : "Bó hoa thiết kế")
                .sampleImageUrl(firstProduct != null ? firstProduct.getThumbnailUrl() : null)
                .itemsSummary(buildItemsSummary(o))
                .assignedFloristId(o.getAssignedFlorist() != null ? o.getAssignedFlorist().getId() : null)
                .assignedFloristName(o.getAssignedFlorist() != null ? o.getAssignedFlorist().getFullName() : null)
                .latestPreview(latest)
                .previewHistory(historyDtos)
                .autoApproveAt(autoApproveAt)
                .canCurrentUserEdit(canEdit)
                .build();
    }

    private PreviewHistoryDto toPreviewDto(OrderPreview p) {
        return PreviewHistoryDto.builder()
                .id(p.getId())
                .imageUrl(p.getImageUrl())
                .versionNumber(p.getVersionNumber())
                .status(p.getStatus().name())
                .uploadedByName(p.getUploadedByName())
                .customerFeedback(p.getCustomerFeedback())
                .createdAt(p.getCreatedAt())
                .reviewedAt(p.getReviewedAt())
                .build();
    }

    private Product getFirstProduct(Order o) {
        if (o.getItems() == null || o.getItems().isEmpty()) return null;
        return o.getItems().get(0).getProduct();
    }

    private String buildItemsSummary(Order o) {
        if (o.getItems() == null || o.getItems().isEmpty()) return "Đơn hoa thiết kế";
        return o.getItems().stream()
                .map(it -> (it.getProduct() != null ? it.getProduct().getName() : "Hoa") + " x" + it.getQuantity())
                .collect(Collectors.joining(", "));
    }
}