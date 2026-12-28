package flower_backend.service;

import flower_backend.dto.ShippingDtos.*;
import flower_backend.entity.*;
import flower_backend.entity.Shipment.CarrierType;
import flower_backend.entity.Shipment.DeliveryStatus;
import flower_backend.entity.Shipper.ShipperStatus;
import flower_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShippingService {

    private final ShipperRepository shipperRepository;
    private final ShipmentRepository shipmentRepository;
    private final ShipmentStatusLogRepository logRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    @Value("${shipping.webhook.secret:FLOWERCORNER_PARTNER_SECRET_2026}")
    private String webhookSecret;

    // ==================== 1. QUẢN LÝ DANH SÁCH SHIPPER NỘI BỘ ====================

    public List<ShipperDto> getAllShippers() {
        List<Shipment> allShipments = shipmentRepository.findAll();
        return shipperRepository.findAllByOrderByIdAsc().stream()
                .map(s -> {
                    int activeDeliveries = (int) allShipments.stream()
                            .filter(sh -> sh.getShipper() != null && Objects.equals(sh.getShipper().getId(), s.getId()))
                            .filter(sh -> sh.getDeliveryStatus() == DeliveryStatus.WAITING_PICKUP
                                    || sh.getDeliveryStatus() == DeliveryStatus.IN_TRANSIT)
                            .count();
                    return ShipperDto.builder()
                            .id(s.getId())
                            .fullName(s.getFullName())
                            .phone(s.getPhone())
                            .vehiclePlate(s.getVehiclePlate())
                            .areaNote(s.getAreaNote())
                            .status(s.getStatus().name())
                            .isActive(s.getIsActive())
                            .activeDeliveriesCount(activeDeliveries)
                            .build();
                })
                .toList();
    }

    @Transactional
    public ShipperDto createShipper(SaveShipperRequest req) {
        if (req.getFullName() == null || req.getFullName().isBlank() || req.getPhone() == null || req.getPhone().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập đầy đủ họ tên và số điện thoại shipper.");
        }
        String cleanPhone = req.getPhone().trim();
        if (shipperRepository.findByPhone(cleanPhone).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Số điện thoại shipper đã tồn tại trong hệ thống.");
        }

        Shipper saved = shipperRepository.save(Shipper.builder()
                .fullName(req.getFullName().trim())
                .phone(cleanPhone)
                .vehiclePlate(req.getVehiclePlate())
                .areaNote(req.getAreaNote())
                .status(parseShipperStatus(req.getStatus(), ShipperStatus.AVAILABLE))
                .isActive(req.getIsActive() != null ? req.getIsActive() : true)
                .build());

        return ShipperDto.builder()
                .id(saved.getId()).fullName(saved.getFullName()).phone(saved.getPhone())
                .vehiclePlate(saved.getVehiclePlate()).areaNote(saved.getAreaNote())
                .status(saved.getStatus().name()).isActive(saved.getIsActive())
                .activeDeliveriesCount(0)
                .build();
    }

    @Transactional
    public ShipperDto updateShipper(Long id, SaveShipperRequest req) {
        Shipper s = shipperRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy shipper #" + id));
        if (req.getFullName() != null && !req.getFullName().isBlank()) s.setFullName(req.getFullName().trim());
        if (req.getPhone() != null && !req.getPhone().isBlank()) s.setPhone(req.getPhone().trim());
        s.setVehiclePlate(req.getVehiclePlate());
        s.setAreaNote(req.getAreaNote());
        if (req.getStatus() != null) s.setStatus(parseShipperStatus(req.getStatus(), s.getStatus()));
        if (req.getIsActive() != null) s.setIsActive(req.getIsActive());

        Shipper saved = shipperRepository.save(s);
        return ShipperDto.builder()
                .id(saved.getId()).fullName(saved.getFullName()).phone(saved.getPhone())
                .vehiclePlate(saved.getVehiclePlate()).areaNote(saved.getAreaNote())
                .status(saved.getStatus().name()).isActive(saved.getIsActive())
                .build();
    }

    // ==================== 2. DANH SÁCH CHUYẾN GIAO & PHÂN QUYỀN XEM ====================

    @Transactional
    public List<ShipmentItemDto> getShipments(String deliveryStatusFilter, String keyword) {
        String kw = keyword != null ? keyword.trim().toLowerCase() : "";
        User currentUser = getCurrentUserOrNull();
        boolean isAdmin = isCurrentUserAdmin();

        // Đảm bảo mọi đơn hàng hợp lệ đều có bản ghi chuyến giao tương ứng
        List<Order> orders = orderRepository.findAll();
        List<Shipment> items = new ArrayList<>();

        for (Order o : orders) {
            if (o.getStatus() != null && "CANCELLED".equalsIgnoreCase(o.getStatus().name())) {
                Optional<Shipment> existingCancelled = shipmentRepository.findByOrderId(o.getId());
                existingCancelled.ifPresent(items::add);
                continue;
            }
            Shipment sh = shipmentRepository.findByOrderId(o.getId())
                    .orElseGet(() -> createDefaultShipmentForOrder(o));
            items.add(sh);
        }

        return items.stream()
                // Kiểm soát bảo mật: Chỉ Admin hoặc Shipper được phân công mới xem thông tin chuyến giao
                .filter(sh -> isAdmin || isAssignedToUser(sh, currentUser))
                .filter(sh -> deliveryStatusFilter == null || deliveryStatusFilter.isBlank()
                        || "ALL".equalsIgnoreCase(deliveryStatusFilter)
                        || sh.getDeliveryStatus().name().equalsIgnoreCase(deliveryStatusFilter))
                .map(this::toShipmentItemDto)
                .filter(dto -> kw.isEmpty()
                        || (dto.getOrderCode() != null && dto.getOrderCode().toLowerCase().contains(kw))
                        || (dto.getRecipientName() != null && dto.getRecipientName().toLowerCase().contains(kw))
                        || (dto.getRecipientPhone() != null && dto.getRecipientPhone().toLowerCase().contains(kw))
                        || (dto.getTrackingCode() != null && dto.getTrackingCode().toLowerCase().contains(kw))
                        || (dto.getShipperName() != null && dto.getShipperName().toLowerCase().contains(kw)))
                .sorted(Comparator.comparing(ShipmentItemDto::getOrderId).reversed())
                .toList();
    }

    // ==================== 3. GÁN / ĐỔI SHIPPER HOẶC ĐỐI TÁC VẬN CHUYỂN ====================

    @Transactional
    public ShipmentItemDto assignCarrierOrShipper(Long shipmentId, AssignShipmentRequest req) {
        Shipment sh = shipmentRepository.findById(shipmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chuyến giao #" + shipmentId));

        CarrierType carrierType;
        try {
            carrierType = CarrierType.valueOf(req.getCarrierType().toUpperCase());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đơn vị vận chuyển không hợp lệ.");
        }

        String actor = getCurrentOperatorName();
        String logNote;

        if (carrierType == CarrierType.INTERNAL) {
            if (req.getShipperId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn shipper nội bộ để phân công.");
            }
            Shipper shipper = shipperRepository.findById(req.getShipperId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy shipper #" + req.getShipperId()));

            sh.setCarrierType(CarrierType.INTERNAL);
            sh.setShipper(shipper);
            sh.setPartnerName("Đội giao hoa nội bộ");
            if (req.getTrackingCode() != null && !req.getTrackingCode().isBlank()) {
                sh.setTrackingCode(req.getTrackingCode().trim());
            } else if (sh.getTrackingCode() == null || sh.getTrackingCode().isBlank()) {
                sh.setTrackingCode("INT-" + sh.getOrder().getOrderCode());
            }
            sh.setPartnerTrackingUrl(null);

            shipper.setStatus(ShipperStatus.DELIVERING);
            shipperRepository.save(shipper);
            logNote = "Phân công shipper nội bộ: " + shipper.getFullName() + " (" + shipper.getPhone() + ")";
        } else {
            sh.setCarrierType(carrierType);
            sh.setShipper(null);
            String pName = (req.getPartnerName() != null && !req.getPartnerName().isBlank())
                    ? req.getPartnerName().trim()
                    : carrierType.name();
            sh.setPartnerName(pName);

            String tCode = (req.getTrackingCode() != null && !req.getTrackingCode().isBlank())
                    ? req.getTrackingCode().trim()
                    : (carrierType.name().substring(0, 3) + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
            sh.setTrackingCode(tCode);
            sh.setPartnerTrackingUrl(req.getPartnerTrackingUrl());
            logNote = "Điều phối qua đối tác " + pName + " • Mã vận đơn: " + tCode;
        }

        if (req.getDeliveryTimeSlot() != null) sh.setDeliveryTimeSlot(req.getDeliveryTimeSlot());
        if (req.getDeliveryNote() != null) sh.setDeliveryNote(req.getDeliveryNote());
        sh.setAssignedAt(LocalDateTime.now());
        sh.setUpdatedAt(LocalDateTime.now());

        Shipment saved = shipmentRepository.save(sh);
        logRepository.save(ShipmentStatusLog.builder()
                .shipment(saved)
                .fromStatus(saved.getDeliveryStatus().name())
                .toStatus(saved.getDeliveryStatus().name())
                .note(logNote)
                .actorName(actor)
                .build());

        return toShipmentItemDto(saved);
    }

    // ==================== 4. MỞ RỘNG TÍCH HỢP API AHAMOVE / GRABEXPRESS ====================

    @Transactional
    public ShipmentItemDto dispatchPartnerApi(Long shipmentId, String providerCode) {
        Shipment sh = shipmentRepository.findById(shipmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chuyến giao #" + shipmentId));

        CarrierType type = "GRAB_EXPRESS".equalsIgnoreCase(providerCode)
                ? CarrierType.GRAB_EXPRESS
                : CarrierType.AHAMOVE;

        String prefix = type == CarrierType.GRAB_EXPRESS ? "GRB" : "AHA";
        String generatedCode = prefix + "-" + System.currentTimeMillis() % 1000000 + "-" + sh.getOrder().getOrderCode();
        String trackingUrl = type == CarrierType.GRAB_EXPRESS
                ? "https://express.grab.com/track/" + generatedCode
                : "https://ahamove.com/tracking/" + generatedCode;

        sh.setCarrierType(type);
        sh.setShipper(null);
        sh.setPartnerName(type == CarrierType.GRAB_EXPRESS ? "GrabExpress API" : "Ahamove API");
        sh.setTrackingCode(generatedCode);
        sh.setPartnerTrackingUrl(trackingUrl);
        sh.setAssignedAt(LocalDateTime.now());
        sh.setUpdatedAt(LocalDateTime.now());

        Shipment saved = shipmentRepository.save(sh);
        logRepository.save(ShipmentStatusLog.builder()
                .shipment(saved)
                .fromStatus(saved.getDeliveryStatus().name())
                .toStatus(saved.getDeliveryStatus().name())
                .note("Đẩy đơn tự động qua " + saved.getPartnerName() + " • Mã vận đơn: " + generatedCode)
                .actorName(getCurrentOperatorName())
                .build());

        return toShipmentItemDto(saved);
    }

    // ==================== 5. CẬP NHẬT TRẠNG THÁI & ẢNH BẰNG CHỨNG GIAO HÀNG ====================

    @Transactional
    public ShipmentItemDto updateDeliveryStatus(Long shipmentId, UpdateDeliveryStatusRequest req) {
        Shipment sh = shipmentRepository.findById(shipmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chuyến giao #" + shipmentId));

        // Kiểm soát quyền cập nhật: Admin hoặc đúng shipper được phân công
        if (!isCurrentUserAdmin() && !isAssignedToUser(sh, getCurrentUserOrNull())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không được phân công chuyến giao này.");
        }

        DeliveryStatus newStatus;
        try {
            newStatus = DeliveryStatus.valueOf(req.getDeliveryStatus().toUpperCase());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trạng thái giao hàng không hợp lệ.");
        }

        if (newStatus == DeliveryStatus.DELIVERED) {
            String proof = (req.getProofImageUrl() != null && !req.getProofImageUrl().isBlank())
                    ? req.getProofImageUrl().trim()
                    : sh.getProofImageUrl();
            if (proof == null || proof.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bắt buộc cung cấp ảnh xác nhận giao thành công.");
            }
            sh.setProofImageUrl(proof);
            sh.setDeliveredAt(LocalDateTime.now());
            sh.setFailureReason(null);
        } else if (newStatus == DeliveryStatus.FAILED) {
            if (req.getFailureReason() == null || req.getFailureReason().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập lý do giao thất bại.");
            }
            sh.setFailureReason(req.getFailureReason().trim());
        }

        if (req.getProofImageUrl() != null && !req.getProofImageUrl().isBlank()) {
            sh.setProofImageUrl(req.getProofImageUrl().trim());
        }

        String oldStatus = sh.getDeliveryStatus().name();
        sh.setDeliveryStatus(newStatus);
        sh.setUpdatedAt(LocalDateTime.now());

        // Đồng bộ trạng thái ngược về bảng Order và trạng thái Shipper nội bộ
        syncOrderAndShipperState(sh, newStatus);

        Shipment saved = shipmentRepository.save(sh);
        logRepository.save(ShipmentStatusLog.builder()
                .shipment(saved)
                .fromStatus(oldStatus)
                .toStatus(newStatus.name())
                .note(req.getNote() != null && !req.getNote().isBlank() ? req.getNote().trim() : buildDefaultStatusNote(newStatus, saved))
                .proofImageUrl(saved.getProofImageUrl())
                .actorName(getCurrentOperatorName())
                .build());

        return toShipmentItemDto(saved);
    }

    // ==================== 6. WEBHOOK CALLBACK TỪ ĐỐI TÁC (XÁC THỰC SECRET) ====================

    @Transactional
    public ShipmentItemDto handlePartnerCallback(String incomingSecret, PartnerWebhookPayload payload) {
        if (incomingSecret == null || !incomingSecret.equals(webhookSecret)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chữ ký xác thực callback đối tác giao hàng không hợp lệ.");
        }
        if (payload.getTrackingCode() == null || payload.getTrackingCode().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu mã vận đơn trackingCode từ đối tác.");
        }

        Shipment sh = shipmentRepository.findByTrackingCode(payload.getTrackingCode().trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy vận đơn " + payload.getTrackingCode()));

        String pStatus = payload.getPartnerStatus() != null ? payload.getPartnerStatus().toUpperCase() : "";
        DeliveryStatus mapped = switch (pStatus) {
            case "PICKED_UP", "IN_TRANSIT", "DELIVERING" -> DeliveryStatus.IN_TRANSIT;
            case "COMPLETED", "DELIVERED" -> DeliveryStatus.DELIVERED;
            case "CANCELLED", "FAILED", "RETURNED" -> DeliveryStatus.FAILED;
            default -> sh.getDeliveryStatus();
        };

        String oldStatus = sh.getDeliveryStatus().name();
        sh.setDeliveryStatus(mapped);
        if (payload.getProofImageUrl() != null && !payload.getProofImageUrl().isBlank()) {
            sh.setProofImageUrl(payload.getProofImageUrl().trim());
        }
        if (mapped == DeliveryStatus.DELIVERED) {
            sh.setDeliveredAt(LocalDateTime.now());
        } else if (mapped == DeliveryStatus.FAILED) {
            sh.setFailureReason(payload.getNote() != null ? payload.getNote() : "Đối tác báo giao không thành công");
        }
        sh.setUpdatedAt(LocalDateTime.now());

        syncOrderAndShipperState(sh, mapped);

        Shipment saved = shipmentRepository.save(sh);
        logRepository.save(ShipmentStatusLog.builder()
                .shipment(saved)
                .fromStatus(oldStatus)
                .toStatus(mapped.name())
                .note("[Webhook " + saved.getPartnerName() + "] " + (payload.getNote() != null ? payload.getNote() : pStatus))
                .proofImageUrl(saved.getProofImageUrl())
                .actorName("Webhook " + saved.getPartnerName())
                .build());

        return toShipmentItemDto(saved);
    }

    // ==================== HELPERS ====================

    private Shipment createDefaultShipmentForOrder(Order o) {
        DeliveryStatus initialStatus = DeliveryStatus.WAITING_PICKUP;
        if (o.getStatus() != null) {
            String st = o.getStatus().name();
            if ("SHIPPING".equalsIgnoreCase(st)) initialStatus = DeliveryStatus.IN_TRANSIT;
            else if ("COMPLETED".equalsIgnoreCase(st)) initialStatus = DeliveryStatus.DELIVERED;
            else if ("CANCELLED".equalsIgnoreCase(st)) initialStatus = DeliveryStatus.FAILED;
        }

        Shipment created = shipmentRepository.save(Shipment.builder()
                .order(o)
                .carrierType(CarrierType.INTERNAL)
                .deliveryStatus(initialStatus)
                .deliveryTimeSlot(resolveOrderField(o, "getDeliveryTimeSlot", "getTimeSlot", "getDeliveryTime"))
                .deliveryNote(resolveOrderField(o, "getNote", "getOrderNote", "getMessage"))
                .build());

        logRepository.save(ShipmentStatusLog.builder()
                .shipment(created)
                .fromStatus(null)
                .toStatus(initialStatus.name())
                .note("Khởi tạo phiếu điều phối giao hàng từ đơn #" + o.getOrderCode())
                .actorName("Hệ thống")
                .build());

        return created;
    }

    private void syncOrderAndShipperState(Shipment sh, DeliveryStatus status) {
        Order order = sh.getOrder();
        if (order != null && order.getStatus() != null) {
            try {
                if (status == DeliveryStatus.IN_TRANSIT) {
                    order.setStatus(Order.OrderStatus.valueOf("SHIPPING"));
                } else if (status == DeliveryStatus.DELIVERED) {
                    order.setStatus(Order.OrderStatus.valueOf("COMPLETED"));
                }
                orderRepository.save(order);
            } catch (Exception ignored) {
            }
        }

        if (sh.getShipper() != null && (status == DeliveryStatus.DELIVERED || status == DeliveryStatus.FAILED)) {
            Shipper sp = sh.getShipper();
            sp.setStatus(ShipperStatus.AVAILABLE);
            shipperRepository.save(sp);
        }
    }

    private ShipmentItemDto toShipmentItemDto(Shipment sh) {
        Order o = sh.getOrder();
        String itemsSummary = (o == null || o.getItems() == null) ? "" : o.getItems().stream()
                .map(it -> (it.getProduct() != null ? it.getProduct().getName() : "Sản phẩm hoa") + " x" + it.getQuantity())
                .collect(Collectors.joining(", "));

        List<ShipmentLogDto> logs = logRepository.findByShipmentIdOrderByCreatedAtDescIdDesc(sh.getId()).stream()
                .map(l -> ShipmentLogDto.builder()
                        .id(l.getId())
                        .fromStatus(l.getFromStatus())
                        .toStatus(l.getToStatus())
                        .note(l.getNote())
                        .proofImageUrl(l.getProofImageUrl())
                        .actorName(l.getActorName())
                        .createdAt(l.getCreatedAt())
                        .build())
                .toList();

        return ShipmentItemDto.builder()
                .shipmentId(sh.getId())
                .orderId(o != null ? o.getId() : null)
                .orderCode(o != null ? o.getOrderCode() : "--")
                .orderStatus(o != null && o.getStatus() != null ? o.getStatus().name() : "--")
                .paymentStatus(o != null && o.getPaymentStatus() != null ? o.getPaymentStatus().name() : "--")
                .finalAmount(o != null && o.getFinalAmount() != null ? o.getFinalAmount() : BigDecimal.ZERO)
                .recipientName(resolveOrderField(o, "getReceiverName", "getRecipientName", "getSenderName"))
                .recipientPhone(resolveOrderField(o, "getReceiverPhone", "getRecipientPhone", "getSenderPhone"))
                .deliveryAddress(resolveOrderField(o, "getShippingAddress", "getDeliveryAddress", "getReceiverAddress", "getAddress"))
                .deliveryTimeSlot(sh.getDeliveryTimeSlot())
                .deliveryNote(sh.getDeliveryNote())
                .itemsSummary(itemsSummary)
                .carrierType(sh.getCarrierType().name())
                .shipperId(sh.getShipper() != null ? sh.getShipper().getId() : null)
                .shipperName(sh.getShipper() != null ? sh.getShipper().getFullName() : null)
                .shipperPhone(sh.getShipper() != null ? sh.getShipper().getPhone() : null)
                .partnerName(sh.getPartnerName())
                .trackingCode(sh.getTrackingCode())
                .partnerTrackingUrl(sh.getPartnerTrackingUrl())
                .deliveryStatus(sh.getDeliveryStatus().name())
                .proofImageUrl(sh.getProofImageUrl())
                .failureReason(sh.getFailureReason())
                .assignedAt(sh.getAssignedAt())
                .deliveredAt(sh.getDeliveredAt())
                .logs(logs)
                .build();
    }

    private String resolveOrderField(Order o, String... methodNames) {
        if (o == null) return "";
        for (String name : methodNames) {
            try {
                Object val = o.getClass().getMethod(name).invoke(o);
                if (val != null && !val.toString().isBlank()) return val.toString();
            } catch (Exception ignored) {
            }
        }
        return "";
    }

    private String buildDefaultStatusNote(DeliveryStatus st, Shipment sh) {
        return switch (st) {
            case WAITING_PICKUP -> "Đơn hoa đã sẵn sàng, chờ shipper nhận đơn";
            case IN_TRANSIT -> "Shipper đang trên đường giao hoa tới người nhận";
            case DELIVERED -> "Giao hoa thành công • Đã lưu ảnh bằng chứng bàn giao";
            case FAILED -> "Giao thất bại: " + (sh.getFailureReason() != null ? sh.getFailureReason() : "");
        };
    }

    private ShipperStatus parseShipperStatus(String raw, ShipperStatus fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return ShipperStatus.valueOf(raw.toUpperCase());
        } catch (Exception e) {
            return fallback;
        }
    }

    private boolean isAssignedToUser(Shipment sh, User user) {
        if (user == null || sh.getShipper() == null) return false;
        if (sh.getShipper().getUser() != null && Objects.equals(sh.getShipper().getUser().getId(), user.getId())) {
            return true;
        }
        return user.getPhone() != null && user.getPhone().equals(sh.getShipper().getPhone());
    }

    private boolean isCurrentUserAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return false;
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equalsIgnoreCase(a.getAuthority()));
    }

    private User getCurrentUserOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return null;
        if (auth.getPrincipal() instanceof User u) return u;
        return userRepository.findByEmail(auth.getName()).orElse(null);
    }

    private String getCurrentOperatorName() {
        User u = getCurrentUserOrNull();
        return u != null ? u.getFullName() : "Điều phối viên";
    }
}