package flower_backend.controller;

import flower_backend.dto.CheckoutDtos.*;
import flower_backend.exception.CheckoutException;
import flower_backend.service.CheckoutOtpService;
import flower_backend.service.DeliverySlotService;
import flower_backend.service.GuestCheckoutService;
import flower_backend.service.ShippingFeeService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/storefront/checkout")
public class GuestCheckoutController {
    private final GuestCheckoutService checkoutService;
    private final DeliverySlotService slotService;
    private final ShippingFeeService shippingService;
    private final CheckoutOtpService otpService;

    public record MessageResponse(String message) {}

    public GuestCheckoutController(GuestCheckoutService checkoutService,
                                   DeliverySlotService slotService,
                                   ShippingFeeService shippingService,
                                   CheckoutOtpService otpService) {
        this.checkoutService = checkoutService;
        this.slotService = slotService;
        this.shippingService = shippingService;
        this.otpService = otpService;
    }

    @GetMapping("/districts")
    public Map<String, BigDecimal> getDistricts() {
        return shippingService.getDistrictFeeTable();
    }

    @GetMapping("/delivery-slots")
    public List<DeliverySlotResponse> getSlots(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return slotService.getSlotsForDate(date);
    }

    @PostMapping("/shipping-fee")
    public ShippingFeeResponse calculateShipping(@Valid @RequestBody ShippingFeeRequest req) {
        return shippingService.calculate(req.district(), req.recipientLat(), req.recipientLng(), req.subtotalAmount());
    }

    @PostMapping("/quote")
    public CartQuoteResponse quoteCart(@Valid @RequestBody CartQuoteRequest req) {
        return checkoutService.calculateQuote(req);
    }

    @GetMapping("/voucher-preview")
    public VoucherPreviewResponse previewVoucher(@RequestParam String code,
                                                 @RequestParam(defaultValue = "0") BigDecimal subtotal) {
        return checkoutService.previewVoucher(code, subtotal);
    }

    @PostMapping("/otp/send")
    public SendOtpResponse sendOtp(@Valid @RequestBody SendOtpRequest req, HttpServletRequest httpReq) {
        String ip = Optional.ofNullable(httpReq.getHeader("X-Forwarded-For"))
                .map(h -> h.split(",")[0].trim())
                .filter(s -> !s.isEmpty())
                .orElse(httpReq.getRemoteAddr());
        return otpService.sendOtp(req.phone(), ip);
    }

    @PostMapping("/otp/verify")
    public VerifyOtpResponse verifyOtp(@Valid @RequestBody VerifyOtpRequest req) {
        return otpService.verifyOtp(req.phone(), req.otpCode());
    }

    @PostMapping("/orders")
    public OrderResponse createOrder(@Valid @RequestBody CreateGuestOrderRequest req,
                                     Authentication authentication) {
        Long authUserId = extractUserIdIfAuthenticated(authentication);
        return checkoutService.createGuestOrder(req, authUserId);
    }

    @GetMapping("/orders/lookup")
    public OrderResponse lookupOrder(@RequestParam String orderCode, @RequestParam String phone) {
        return checkoutService.lookupOrder(orderCode, phone);
    }

    private Long extractUserIdIfAuthenticated(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return null;
        }
        // TODO: Nếu dự án có CustomUserDetails chứa getId(), trả về userId để tài khoản đã đăng nhập bỏ qua bước OTP
        return null;
    }

    @ExceptionHandler(CheckoutException.class)
    public ResponseEntity<MessageResponse> handleCheckoutError(CheckoutException ex) {
        return ResponseEntity.status(ex.getStatus()).body(new MessageResponse(ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<MessageResponse> handleValidation(MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(err -> err.getDefaultMessage())
                .orElse("Dữ liệu đặt hàng không hợp lệ.");
        return ResponseEntity.badRequest().body(new MessageResponse(msg));
    }
}