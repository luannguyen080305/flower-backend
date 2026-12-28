package flower_backend.controller;

import flower_backend.entity.Order;
import flower_backend.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/webhooks")
@RequiredArgsConstructor
public class WebhookController {

    private final OrderRepository orderRepository;

    // Regex tự động bắt mã đơn hàng dạng FC + 6 ký tự (VD: FC8A12B3) trong nội dung chuyển khoản
    private static final Pattern ORDER_CODE_PATTERN = Pattern.compile("FC[A-Z0-9]{6}", Pattern.CASE_INSENSITIVE);

    @PostMapping("/payment")
    public ResponseEntity<?> handleBankWebhook(@RequestBody Map<String, Object> payload) {
        // Hỗ trợ cả key của SePay (content, transferAmount) lẫn PayOS / custom (description, amount)
        String content = String.valueOf(payload.getOrDefault("content", payload.getOrDefault("description", "")));
        Object amountObj = payload.getOrDefault("transferAmount", payload.getOrDefault("amount", 0));
        BigDecimal receivedAmount = new BigDecimal(String.valueOf(amountObj));

        Matcher matcher = ORDER_CODE_PATTERN.matcher(content);
        if (!matcher.find()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Không tìm thấy mã đơn hợp lệ trong nội dung CK"));
        }

        String orderCode = matcher.group().toUpperCase();
        Optional<Order> optionalOrder = orderRepository.findByOrderCode(orderCode);

        if (optionalOrder.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Không tồn tại đơn hàng: " + orderCode));
        }

        Order order = optionalOrder.get();
        if (receivedAmount.compareTo(order.getFinalAmount()) >= 0) {
            order.setPaymentStatus(Order.PaymentStatus.PAID);
            orderRepository.save(order);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Đã gạch nợ tự động cho đơn " + orderCode,
                    "orderCode", orderCode
            ));
        }

        return ResponseEntity.badRequest().body(Map.of(
                "success", false,
                "message", "Số tiền chuyển khoản chưa đủ so với giá trị đơn hàng"
        ));
    }
}