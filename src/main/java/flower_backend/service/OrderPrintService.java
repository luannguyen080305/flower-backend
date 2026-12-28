package flower_backend.service;

import flower_backend.dto.OrderPrintDto;
import flower_backend.dto.OrderPrintDto.PrintOrderItemDto;
import flower_backend.entity.Order;
import flower_backend.entity.OrderStatusLog;
import flower_backend.entity.User;
import flower_backend.repository.OrderRepository;
import flower_backend.repository.OrderStatusLogRepository;
import flower_backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderPrintService {

    private final OrderRepository orderRepository;
    private final OrderStatusLogRepository statusLogRepository;
    private final UserRepository userRepository;

    public OrderPrintDto getPrintableOrderData(Long orderId) {
        User operator = getCurrentUserOrThrow();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        verifyPrintAccess(order, operator);

        boolean isAnonymous = Boolean.TRUE.equals(order.getIsAnonymous());
        boolean isFast90m = order.getItems() != null && order.getItems().stream()
                .anyMatch(it -> it.getProduct() != null
                        && it.getProduct().getDeliverySla() != null
                        && "FAST_90M".equalsIgnoreCase(it.getProduct().getDeliverySla().name()));

        // Chỉ thu tiền mặt nếu đơn thanh toán COD và chưa trả tiền
        boolean needCollectCod = order.getPaymentMethod() != null
                && "COD".equalsIgnoreCase(order.getPaymentMethod().name())
                && order.getPaymentStatus() != null
                && "UNPAID".equalsIgnoreCase(order.getPaymentStatus().name());

        BigDecimal codAmount = needCollectCod && order.getFinalAmount() != null
                ? order.getFinalAmount()
                : BigDecimal.ZERO;

        List<PrintOrderItemDto> itemDtos = order.getItems() == null ? List.of() : order.getItems().stream()
                .map(it -> PrintOrderItemDto.builder()
                        .productName(it.getProduct() != null ? it.getProduct().getName() : "Sản phẩm hoa tươi")
                        .variantName(it.getVariantName() != null ? it.getVariantName() : "Tiêu chuẩn")
                        .quantity(it.getQuantity())
                        .build())
                .toList();

        return OrderPrintDto.builder()
                .orderId(order.getId())
                .orderCode(order.getOrderCode())
                .qrPayload("DOFLORIST:" + order.getOrderCode())
                .orderStatus(order.getStatus() != null ? order.getStatus().name() : "PENDING")
                .deliveryTypeLabel(isFast90m ? "GIAO NHANH 90 PHÚT" : "ĐẶT TRƯỚC / TIÊU CHUẨN")
                .receiverName(order.getReceiverName())
                .receiverPhone(order.getReceiverPhone())
                .shippingAddress(order.getShippingAddress())
                .deliveryTime(order.getDeliveryTime())
                .anonymous(isAnonymous)
                .senderDisplayName(isAnonymous ? "Người gửi ẩn danh" : order.getSenderName())
                .senderDisplayPhone(isAnonymous ? "Ẩn theo yêu cầu" : order.getSenderPhone())
                .cardMessage(order.getCardMessage())
                .bannerMessage(order.getBannerMessage())
                .paymentMethod(order.getPaymentMethod() != null ? order.getPaymentMethod().name() : "COD")
                .paymentStatus(order.getPaymentStatus() != null ? order.getPaymentStatus().name() : "UNPAID")
                .codAmountToCollect(codAmount)
                .items(itemDtos)
                .generatedAt(LocalDateTime.now())
                .build();
    }

    @Transactional
    public void recordPrintAction(Long orderId, String printMode) {
        User operator = getCurrentUserOrThrow();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."));

        verifyPrintAccess(order, operator);

        String modeLabel = switch (printMode) {
            case "CARD_ONLY" -> "Thiệp chúc mừng (A6)";
            case "BOTH" -> "Phiếu giao hàng (A5) & Thiệp (A6)";
            default -> "Phiếu giao hàng (A5)";
        };

        String currentSt = order.getStatus() != null ? order.getStatus().name() : "PENDING";
        statusLogRepository.save(OrderStatusLog.builder()
                .order(order)
                .fromStatus(currentSt)
                .toStatus(currentSt)
                .changedById(operator.getId())
                .changedByName(operator.getFullName())
                .changedByRole(operator.getRole().name())
                .note("Xuất bản in: " + modeLabel)
                .createdAt(LocalDateTime.now())
                .build());
    }

    private void verifyPrintAccess(Order order, User operator) {
        String role = operator.getRole() != null ? operator.getRole().name() : "";
        if ("ADMIN".equals(role) || "SHIPPER".equals(role)) {
            return;
        }
        // Nếu là FLORIST, chỉ cho phép xem/in thông tin người nhận đối với đơn được giao cho mình hoặc chưa phân công
        if ("FLORIST".equals(role)
                && order.getAssignedFlorist() != null
                && !Objects.equals(order.getAssignedFlorist().getId(), operator.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Bạn chỉ được phép xem và in thông tin người nhận của đơn hàng được phân công cho mình."
            );
        }
    }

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
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không xác định được nhân sự.")));
    }
}