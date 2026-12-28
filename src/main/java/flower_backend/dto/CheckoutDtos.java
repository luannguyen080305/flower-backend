package flower_backend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class CheckoutDtos {

    public record ShippingFeeRequest(
            @NotBlank(message = "Vui lòng chọn quận/huyện giao hàng")
            String district,
            Double recipientLat,
            Double recipientLng,
            @DecimalMin(value = "0.0")
            BigDecimal subtotalAmount
    ) {}

    public record ShippingFeeResponse(
            String district,
            BigDecimal shippingFee,
            Double distanceKm,
            boolean freeShippingApplied,
            String note
    ) {}

    public record DeliverySlotResponse(
            String slotCode,
            String label,
            boolean express,
            boolean available,
            int remaining,
            int capacity,
            String reason
    ) {}

    public record SendOtpRequest(
            @NotBlank(message = "Vui lòng nhập số điện thoại")
            @Pattern(regexp = "^(\\+84|0)(3|5|7|8|9)[0-9]{8}$", message = "Số điện thoại Việt Nam không hợp lệ")
            String phone
    ) {}

    public record SendOtpResponse(
            String phone,
            int expiresInSeconds,
            int resendCooldownSeconds,
            int remainingSendsThisHour,
            String message,
            String devOtpCode
    ) {}

    public record VerifyOtpRequest(
            @NotBlank(message = "Vui lòng nhập số điện thoại")
            @Pattern(regexp = "^(\\+84|0)(3|5|7|8|9)[0-9]{8}$", message = "Số điện thoại không hợp lệ")
            String phone,
            @NotBlank(message = "Vui lòng nhập mã OTP")
            @Pattern(regexp = "^[0-9]{6}$", message = "Mã OTP gồm đúng 6 chữ số")
            String otpCode
    ) {}

    public record VerifyOtpResponse(
            boolean verified,
            String otpVerificationToken,
            int tokenExpiresInSeconds,
            String message
    ) {}

    // Backend chỉ dùng id + quantity; mọi giá do Client gửi lên đều bị bỏ qua và tra lại DB
    public record AddonItemDto(
            @NotNull(message = "Thiếu mã quà tặng đi kèm")
            Long id,
            String name,
            BigDecimal price,
            @Min(value = 1, message = "Số lượng quà tặng tối thiểu là 1")
            @Max(value = 20, message = "Số lượng quà tặng tối đa là 20")
            Integer quantity
    ) {}

    public record OrderItemRequest(
            @NotNull(message = "Thiếu mã sản phẩm")
            Long productId,
            Long variantId,
            @Size(max = 200)
            String productName,
            @Size(max = 80)
            String variantName,
            @Size(max = 500)
            String imageUrl,
            @NotNull
            @Min(value = 1, message = "Số lượng tối thiểu là 1")
            @Max(value = 99, message = "Số lượng tối đa mỗi mẫu là 99")
            Integer quantity,
            @Size(max = 500)
            String greetingMessage,
            @Size(max = 120)
            String bannerText,
            @Valid
            List<AddonItemDto> selectedAddons
    ) {}

    public record CartQuoteRequest(
            String district,
            Double recipientLat,
            Double recipientLng,
            @Size(max = 50)
            String voucherCode,
            @NotEmpty(message = "Giỏ hàng không được để trống")
            @Valid
            List<OrderItemRequest> items
    ) {}

    public record QuotedAddonDto(
            Long id,
            String name,
            BigDecimal unitPrice,
            int quantity,
            BigDecimal lineTotal
    ) {}

    public record QuotedItemDto(
            Long productId,
            Long variantId,
            String productName,
            String variantName,
            String imageUrl,
            BigDecimal flowerUnitPrice,
            BigDecimal addonsUnitTotal,
            BigDecimal finalUnitPrice,
            int quantity,
            BigDecimal lineTotal,
            boolean available,
            String stockMessage,
            String greetingMessage,
            String bannerText,
            List<QuotedAddonDto> selectedAddons
    ) {}

    public record CartQuoteResponse(
            List<QuotedItemDto> items,
            boolean allItemsAvailable,
            BigDecimal subtotalAmount,
            String district,
            BigDecimal shippingFee,
            Double shippingDistanceKm,
            boolean freeShippingApplied,
            String shippingNote,
            boolean voucherValid,
            String voucherCode,
            BigDecimal discountAmount,
            String voucherMessage,
            BigDecimal totalAmount,
            List<String> warnings
    ) {}

    public record CreateGuestOrderRequest(
            @NotBlank(message = "Vui lòng nhập họ tên người đặt")
            @Size(max = 120)
            String buyerName,
            @NotBlank(message = "Vui lòng nhập số điện thoại người đặt")
            @Pattern(regexp = "^(\\+84|0)(3|5|7|8|9)[0-9]{8}$", message = "Số điện thoại người đặt không hợp lệ")
            String buyerPhone,
            @Email(message = "Email không đúng định dạng")
            @Size(max = 150)
            String buyerEmail,

            @NotBlank(message = "Vui lòng nhập tên người nhận")
            @Size(max = 120)
            String recipientName,
            @NotBlank(message = "Vui lòng nhập số điện thoại người nhận")
            @Pattern(regexp = "^(\\+84|0)(3|5|7|8|9)[0-9]{8}$", message = "Số điện thoại người nhận không hợp lệ")
            String recipientPhone,
            @NotBlank(message = "Vui lòng chọn quận/huyện giao hàng")
            @Size(max = 80)
            String district,
            @NotBlank(message = "Vui lòng nhập địa chỉ chi tiết người nhận")
            @Size(min = 5, max = 255, message = "Địa chỉ chi tiết tối thiểu 5 ký tự")
            String addressDetail,
            Double recipientLat,
            Double recipientLng,

            @Size(max = 300)
            String deliveryNote,
            @Size(max = 500)
            String greetingMessage,
            boolean isAnonymous,

            @NotNull(message = "Vui lòng chọn ngày giao hàng")
            LocalDate deliveryDate,
            @NotBlank(message = "Vui lòng chọn khung giờ giao hàng")
            String deliverySlotCode,

            @Size(max = 50)
            String voucherCode,

            BigDecimal expectedTotalAmount,

            @NotBlank(message = "Vui lòng chọn phương thức thanh toán")
            @Pattern(regexp = "^(COD|BANK_TRANSFER)$", message = "Phương thức thanh toán không hợp lệ")
            String paymentMethod,

            String otpVerificationToken,
            boolean saveAddressConsent,

            @NotEmpty(message = "Giỏ hàng không được để trống")
            @Valid
            List<OrderItemRequest> items
    ) {}

    public record OrderItemResponse(
            Long productId,
            Long variantId,
            String productName,
            String variantName,
            String imageUrl,
            BigDecimal unitPrice,
            int quantity,
            BigDecimal lineTotal,
            String greetingMessage,
            String bannerText,
            List<QuotedAddonDto> selectedAddons
    ) {}

    public record OrderResponse(
            String orderCode,
            String orderStatus,
            String paymentMethod,
            String paymentStatus,
            String buyerName,
            String buyerPhoneMasked,
            String recipientName,
            String fullAddress,
            LocalDate deliveryDate,
            String deliverySlotLabel,
            boolean isAnonymous,
            String greetingMessage,
            String deliveryNote,
            BigDecimal subtotalAmount,
            BigDecimal shippingFee,
            Double shippingDistanceKm,
            BigDecimal discountAmount,
            String voucherCode,
            BigDecimal totalAmount,
            String estimatedNote,
            String createdAt,
            List<OrderItemResponse> items
    ) {}

    public record VoucherPreviewResponse(
            boolean valid,
            String code,
            BigDecimal discountAmount,
            String message
    ) {}
}