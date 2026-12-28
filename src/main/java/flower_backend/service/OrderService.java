package flower_backend.service;

import flower_backend.dto.OrderRequest;
import flower_backend.dto.OrderResponse;
import flower_backend.dto.PromotionDtos.DiscountPreviewResponse;
import flower_backend.entity.*;
import flower_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final OrderPreviewRepository orderPreviewRepository;
    private final PromotionService promotionService;

    // Cấu hình tài khoản nhận tiền VietQR
    private static final String BANK_ID = "MB";
    private static final String ACCOUNT_NO = "0905123456";
    private static final String ACCOUNT_NAME = "SHOP HOA TUOI";

    @Transactional
    public OrderResponse createOrder(OrderRequest req) {
        String orderCode = "FC" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        Order order = Order.builder()
                .orderCode(orderCode)
                .senderName(req.getSenderName())
                .senderPhone(req.getSenderPhone())
                .receiverName(req.getReceiverName())
                .receiverPhone(req.getReceiverPhone())
                .shippingAddress(req.getShippingAddress())
                .shippingFee(req.getShippingFee() != null ? req.getShippingFee() : BigDecimal.ZERO)
                .deliveryTime(req.getDeliveryTime() != null ? req.getDeliveryTime() : LocalDateTime.now().plusMinutes(90))
                .isAnonymous(Boolean.TRUE.equals(req.getIsAnonymous()))
                .cardMessage(req.getCardMessage())
                .bannerMessage(req.getBannerMessage())
                .requirePhotoPreview(req.getRequirePhotoPreview() == null || req.getRequirePhotoPreview())
                .paymentMethod(req.getPaymentMethod() != null ? req.getPaymentMethod() : Order.PaymentMethod.VIETQR)
                .paymentStatus(Order.PaymentStatus.UNPAID)
                .status(Order.OrderStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .build();

        BigDecimal totalAmount = BigDecimal.ZERO;
        List<OrderItem> orderItems = new ArrayList<>();

        for (OrderRequest.CartItemDTO itemDto : req.getItems()) {
            Product product = productRepository.findById(itemDto.getProductId())
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy sản phẩm ID: " + itemDto.getProductId()));

            BigDecimal unitPrice = (product.getSalePrice() != null && product.getSalePrice().compareTo(BigDecimal.ZERO) > 0)
                    ? product.getSalePrice() : product.getPrice();

            // Cộng thêm phụ phí nếu khách chọn size Lớn (+20%) hoặc VIP (+50%)
            if ("Lớn".equalsIgnoreCase(itemDto.getVariantName())) {
                unitPrice = unitPrice.multiply(BigDecimal.valueOf(1.2)).setScale(0, RoundingMode.HALF_UP);
            } else if ("VIP".equalsIgnoreCase(itemDto.getVariantName())) {
                unitPrice = unitPrice.multiply(BigDecimal.valueOf(1.5)).setScale(0, RoundingMode.HALF_UP);
            }

            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(itemDto.getQuantity()));
            totalAmount = totalAmount.add(lineTotal);

            orderItems.add(OrderItem.builder()
                    .order(order)
                    .product(product)
                    .variantName(itemDto.getVariantName() != null ? itemDto.getVariantName() : "Tiêu chuẩn")
                    .quantity(itemDto.getQuantity())
                    .priceAtPurchase(unitPrice)
                    .build());
        }

        order.setItems(orderItems);
        order.setTotalAmount(totalAmount);

        // Kiểm tra & tính giảm giá hoàn toàn phía Backend
        BigDecimal discountAmount = BigDecimal.ZERO;
        boolean hasVoucher = req.getVoucherCode() != null && !req.getVoucherCode().isBlank();
        if (hasVoucher) {
            DiscountPreviewResponse preview = promotionService.previewAndValidateVoucher(req.getVoucherCode(), totalAmount);
            if (!preview.isValid()) {
                throw new RuntimeException(preview.getMessage());
            }
            discountAmount = preview.getDiscountAmount();
        }

        order.setDiscountAmount(discountAmount);
        BigDecimal finalAmount = totalAmount.add(order.getShippingFee()).subtract(discountAmount);
        order.setFinalAmount(finalAmount.max(BigDecimal.ZERO));

        Order savedOrder = orderRepository.save(order);

        // Trừ lượt sử dụng & lưu lịch sử áp dụng voucher theo đơn hàng
        if (hasVoucher) {
            promotionService.consumeVoucherForOrder(
                    req.getVoucherCode(),
                    totalAmount,
                    savedOrder.getId(),
                    savedOrder.getOrderCode(),
                    savedOrder.getSenderName(),
                    savedOrder.getSenderPhone()
            );
        }

        String qrUrl = null;
        if (savedOrder.getPaymentMethod() == Order.PaymentMethod.VIETQR) {
            qrUrl = String.format(
                    "https://img.vietqr.io/image/%s-%s-compact2.png?amount=%s&addInfo=%s&accountName=%s",
                    BANK_ID,
                    ACCOUNT_NO,
                    savedOrder.getFinalAmount().toPlainString(),
                    URLEncoder.encode(savedOrder.getOrderCode(), StandardCharsets.UTF_8),
                    URLEncoder.encode(ACCOUNT_NAME, StandardCharsets.UTF_8)
            );
        }

        return OrderResponse.builder()
                .order(savedOrder)
                .vietQrUrl(qrUrl)
                .build();
    }

    @Transactional
    public Order uploadFloristPreview(Long orderId, String photoUrl) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy đơn hàng"));

        OrderPreview preview = OrderPreview.builder()
                .order(order)
                .photoUrl(photoUrl)
                .isApproved(false)
                .uploadedAt(LocalDateTime.now())
                .autoApproveAt(LocalDateTime.now().plusMinutes(15))
                .build();

        orderPreviewRepository.save(preview);
        order.getPreviews().add(preview);
        order.setStatus(Order.OrderStatus.WAITING_APPROVAL);
        return orderRepository.save(order);
    }

    @Transactional
    public Order approvePreviewByCustomer(String orderCode) {
        Order order = orderRepository.findByOrderCode(orderCode)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy mã đơn: " + orderCode));

        order.getPreviews().forEach(p -> p.setIsApproved(true));
        order.setStatus(Order.OrderStatus.DELIVERING);
        return orderRepository.save(order);
    }
}