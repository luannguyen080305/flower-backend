package flower_backend.service;

import flower_backend.dto.CheckoutDtos.*;
import flower_backend.entity.GuestOrder;
import flower_backend.entity.GuestOrderItem;
import flower_backend.exception.CheckoutException;
import flower_backend.repository.GuestOrderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class GuestCheckoutService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String DEFAULT_DISTRICT = "Sơn Trà";
    private static final DateTimeFormatter MYSQL_DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern TIME_PATTERN = Pattern.compile("(\\d{1,2}):(\\d{2})");

    private final GuestOrderRepository orderRepo;
    private final DeliverySlotService slotService;
    private final ShippingFeeService shippingService;
    private final JdbcTemplate jdbcTemplate;

    private record AuthoritativeProduct(
            String productName,
            String variantName,
            String imageUrl,
            BigDecimal unitPrice,
            boolean active,
            Integer stockQuantity
    ) {}

    private record AuthoritativeAddon(
            Long id,
            String name,
            BigDecimal unitPrice,
            boolean active
    ) {}

    public GuestCheckoutService(GuestOrderRepository orderRepo,
                                DeliverySlotService slotService,
                                ShippingFeeService shippingService,
                                JdbcTemplate jdbcTemplate) {
        this.orderRepo = orderRepo;
        this.slotService = slotService;
        this.shippingService = shippingService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public CartQuoteResponse calculateQuote(CartQuoteRequest req) {
        if (req == null || req.items() == null || req.items().isEmpty()) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "Giỏ hàng đang trống.");
        }

        List<QuotedItemDto> quotedItems = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        boolean allAvailable = true;
        BigDecimal subtotal = BigDecimal.ZERO;

        for (OrderItemRequest itemReq : req.items()) {
            if (itemReq == null) {
                continue;
            }
            int qty = Math.max(1, itemReq.quantity());
            AuthoritativeProduct product = resolveAuthoritativeProduct(itemReq.productId(), itemReq.variantId());

            boolean itemAvailable = product.active()
                    && (product.stockQuantity() == null || product.stockQuantity() >= qty);
            String stockMsg = null;

            if (!product.active()) {
                stockMsg = "Sản phẩm hiện đã ngừng bán.";
                allAvailable = false;
                warnings.add("\"" + product.productName() + "\" đã ngừng kinh doanh.");
            } else if (product.stockQuantity() != null && product.stockQuantity() <= 0) {
                stockMsg = "Sản phẩm tạm hết hoa trong ngày.";
                allAvailable = false;
                warnings.add("\"" + product.productName() + "\" hiện đã hết hàng.");
            } else if (product.stockQuantity() != null && product.stockQuantity() < qty) {
                stockMsg = "Chỉ còn " + product.stockQuantity() + " sản phẩm khả dụng.";
                allAvailable = false;
                warnings.add("\"" + product.productName() + "\" chỉ còn " + product.stockQuantity() + " sản phẩm.");
            }

            List<QuotedAddonDto> verifiedAddons = new ArrayList<>();
            BigDecimal addonsUnitTotal = BigDecimal.ZERO;

            if (itemReq.selectedAddons() != null && !itemReq.selectedAddons().isEmpty()) {
                for (AddonItemDto addonReq : itemReq.selectedAddons()) {
                    if (addonReq == null) {
                        continue;
                    }
                    AuthoritativeAddon addon = resolveAuthoritativeAddon(addonReq.id());
                    if (!addon.active()) {
                        itemAvailable = false;
                        allAvailable = false;
                        stockMsg = "Quà tặng kèm \"" + addon.name() + "\" hiện tạm ngừng phục vụ.";
                        warnings.add(stockMsg);
                    }
                    int addonQty = addonReq.quantity() == null ? 1 : Math.max(1, addonReq.quantity());
                    BigDecimal addonLine = addon.unitPrice().multiply(BigDecimal.valueOf(addonQty));
                    addonsUnitTotal = addonsUnitTotal.add(addonLine);
                    verifiedAddons.add(new QuotedAddonDto(
                            addon.id(), addon.name(), addon.unitPrice(), addonQty, addonLine
                    ));
                }
            }

            BigDecimal finalUnitPrice = product.unitPrice().add(addonsUnitTotal);
            BigDecimal lineTotal = finalUnitPrice.multiply(BigDecimal.valueOf(qty));
            if (itemAvailable) {
                subtotal = subtotal.add(lineTotal);
            }

            quotedItems.add(new QuotedItemDto(
                    itemReq.productId(),
                    itemReq.variantId(),
                    product.productName(),
                    product.variantName(),
                    blankToNull(itemReq.imageUrl()) != null ? itemReq.imageUrl().trim() : product.imageUrl(),
                    product.unitPrice(),
                    addonsUnitTotal,
                    finalUnitPrice,
                    qty,
                    lineTotal,
                    itemAvailable,
                    stockMsg,
                    blankToNull(itemReq.greetingMessage()),
                    blankToNull(itemReq.bannerText()),
                    verifiedAddons
            ));
        }

        String district = blankToNull(req.district()) != null ? req.district().trim() : DEFAULT_DISTRICT;
        ShippingFeeResponse ship = shippingService.calculate(
                district, req.recipientLat(), req.recipientLng(), subtotal
        );

        boolean voucherValid = false;
        String voucherCode = null;
        BigDecimal discount = BigDecimal.ZERO;
        String voucherMsg = null;

        if (req.voucherCode() != null && !req.voucherCode().isBlank()) {
            VoucherPreviewResponse v = previewVoucher(req.voucherCode(), subtotal);
            voucherValid = v.valid();
            voucherCode = v.valid() ? v.code() : req.voucherCode().trim().toUpperCase();
            discount = v.valid() ? v.discountAmount() : BigDecimal.ZERO;
            voucherMsg = v.message();
            if (!v.valid()) {
                warnings.add(v.message());
            }
        }

        BigDecimal total = subtotal.add(ship.shippingFee()).subtract(discount);
        if (total.compareTo(BigDecimal.ZERO) < 0) {
            total = BigDecimal.ZERO;
        }

        return new CartQuoteResponse(
                quotedItems,
                allAvailable,
                subtotal,
                ship.district(),
                ship.shippingFee(),
                ship.distanceKm(),
                ship.freeShippingApplied(),
                ship.note(),
                voucherValid,
                voucherCode,
                discount,
                voucherMsg,
                total,
                warnings
        );
    }

    public VoucherPreviewResponse previewVoucher(String code, BigDecimal subtotal) {
        if (code == null || code.isBlank()) {
            return new VoucherPreviewResponse(false, "", BigDecimal.ZERO, "Vui lòng nhập mã giảm giá.");
        }
        String normalized = code.trim().toUpperCase();
        return evaluateVoucherFromDb(normalized, subtotal);
    }

    @Transactional
    public OrderResponse createGuestOrder(CreateGuestOrderRequest req, Long authenticatedUserId) {
        String buyerPhone = CheckoutOtpService.normalizeVnPhone(req.buyerPhone());
        String recipientPhone = CheckoutOtpService.normalizeVnPhone(req.recipientPhone());

        if (!buyerPhone.matches("^0(3|5|7|8|9)[0-9]{8}$")) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "Số điện thoại người đặt không hợp lệ.");
        }
        if (!recipientPhone.matches("^0(3|5|7|8|9)[0-9]{8}$")) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "Số điện thoại người nhận không hợp lệ.");
        }

        // Bước 1: Backend xác thực lại toàn bộ giá hoa, quà kèm, tồn kho, voucher và phí ship
        CartQuoteResponse quote = calculateQuote(new CartQuoteRequest(
                req.district(),
                req.recipientLat(),
                req.recipientLng(),
                req.voucherCode(),
                req.items()
        ));

        if (!quote.allItemsAvailable()) {
            String msg = quote.warnings().isEmpty()
                    ? "Một số sản phẩm trong giỏ đã hết hàng hoặc ngừng bán. Vui lòng cập nhật lại giỏ hàng."
                    : quote.warnings().get(0);
            throw new CheckoutException(HttpStatus.CONFLICT, msg);
        }

        if (req.voucherCode() != null && !req.voucherCode().isBlank() && !quote.voucherValid()) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, quote.voucherMessage());
        }

        if (req.expectedTotalAmount() != null
                && req.expectedTotalAmount().compareTo(quote.totalAmount()) != 0) {
            throw new CheckoutException(HttpStatus.CONFLICT,
                    "Giá sản phẩm, voucher hoặc phí vận chuyển vừa cập nhật thành "
                            + quote.totalAmount().toPlainString() + "đ. Vui lòng kiểm tra lại trước khi xác nhận.");
        }

        // Bước 2: Kiểm tra & khóa chỗ khung giờ giao (đã bỏ bước xác thực OTP SĐT)
        DeliverySlotService.SlotDef slotDef = slotService.validateAndReserveSlot(
                req.deliveryDate(), req.deliverySlotCode().trim()
        );

        String resolvedOrderGreeting = blankToNull(req.greetingMessage());
        if (resolvedOrderGreeting == null) {
            resolvedOrderGreeting = quote.items().stream()
                    .map(QuotedItemDto::greetingMessage)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
        }

        LocalDateTime nowVn = LocalDateTime.now(DeliverySlotService.VN_ZONE);

        GuestOrder order = new GuestOrder();
        order.setOrderCode(generateOrderCode(req.deliveryDate()));
        order.setUserId(authenticatedUserId);
        order.setBuyerName(req.buyerName().trim());
        order.setBuyerPhone(buyerPhone);
        order.setBuyerEmail(blankToNull(req.buyerEmail()));
        order.setRecipientName(req.recipientName().trim());
        order.setRecipientPhone(recipientPhone);
        order.setDistrict(quote.district());
        order.setAddressDetail(req.addressDetail().trim());
        order.setRecipientLat(req.recipientLat());
        order.setRecipientLng(req.recipientLng());
        order.setDeliveryNote(blankToNull(req.deliveryNote()));
        order.setGreetingMessage(resolvedOrderGreeting);
        order.setAnonymous(req.isAnonymous());
        order.setDeliveryDate(req.deliveryDate());
        order.setDeliverySlotCode(slotDef.code());
        order.setDeliverySlotLabel(slotDef.label());
        order.setPaymentMethod("COD"); // Khóa cố định COD kèm cọc 30%
        order.setAddressSaveConsent(req.saveAddressConsent());
        order.setConsentAt(req.saveAddressConsent() ? nowVn : null);
        order.setCreatedAt(nowVn);

        for (QuotedItemDto qi : quote.items()) {
            GuestOrderItem item = new GuestOrderItem();
            item.setOrder(order);
            item.setProductId(qi.productId());
            item.setVariantId(qi.variantId());
            item.setProductName(qi.productName());
            item.setVariantName(qi.variantName());
            item.setImageUrl(qi.imageUrl());
            item.setUnitPrice(qi.finalUnitPrice());
            item.setQuantity(qi.quantity());
            item.setLineTotal(qi.lineTotal());
            item.setGreetingMessage(qi.greetingMessage());
            item.setBannerText(qi.bannerText());
            item.setAddonsJson(serializeAddons(qi.selectedAddons()));
            order.getItems().add(item);
        }

        order.setSubtotalAmount(quote.subtotalAmount());
        order.setShippingFee(quote.shippingFee());
        order.setShippingDistanceKm(quote.shippingDistanceKm());
        order.setDiscountAmount(quote.discountAmount());
        order.setVoucherCode(quote.voucherValid() ? quote.voucherCode() : null);
        order.setTotalAmount(quote.totalAmount());
        order.setOrderStatus("PENDING");
        order.setPaymentStatus("UNPAID");

        // Lưu bản đầy đủ vào guest_orders / guest_order_items
        GuestOrder saved = orderRepo.save(order);

        // Bước 3: Đồng bộ sang bảng orders / order_items (kèm cọc 30% và còn lại 70%)
        syncToAdminOrders(saved, quote, slotDef, nowVn);

        return toResponse(saved, null, null);
    }

    @Transactional(readOnly = true)
    public OrderResponse lookupOrder(String orderCode, String rawPhone) {
        String phone = CheckoutOtpService.normalizeVnPhone(rawPhone);
        String code = orderCode == null ? "" : orderCode.trim().toUpperCase();
        GuestOrder order = orderRepo.findByOrderCodeAndBuyerPhone(code, phone)
                .orElseThrow(() -> new CheckoutException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy đơn hàng khớp với mã đơn và số điện thoại đã nhập."));

        // Ưu tiên đọc trạng thái trực tiếp từ bảng orders (nếu Admin đã chuyển cột Kanban)
        List<String[]> liveStatusRows = jdbcTemplate.query(
                "SELECT status, payment_status FROM orders WHERE order_code = ? LIMIT 1",
                (rs, rowNum) -> new String[]{rs.getString(1), rs.getString(2)},
                code
        );
        String liveOrderStatus = liveStatusRows.isEmpty() ? null : liveStatusRows.get(0)[0];
        String livePaymentStatus = liveStatusRows.isEmpty() ? null : liveStatusRows.get(0)[1];

        return toResponse(order, liveOrderStatus, livePaymentStatus);
    }

    /**
     * Đồng bộ đơn đặt nhanh sang bảng orders và order_items cho Admin Live Order Board.
     */
    private void syncToAdminOrders(GuestOrder saved,
                                   CartQuoteResponse quote,
                                   DeliverySlotService.SlotDef slotDef,
                                   LocalDateTime nowVn) {
        String fullAddress = saved.getAddressDetail() + ", " + saved.getDistrict() + ", Đà Nẵng";
        LocalDateTime deliveryTime = resolveDeliveryDateTime(
                saved.getDeliveryDate(), slotDef.code(), slotDef.label(), nowVn
        );
        String deliveryTimeStr = deliveryTime.format(MYSQL_DATETIME_FMT);

        String bannerMessage = quote.items().stream()
                .map(QuotedItemDto::bannerText)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);

        boolean requirePhotoPreview = saved.getDeliveryNote() != null
                && saved.getDeliveryNote().toLowerCase(Locale.ROOT).contains("chụp ảnh");

        BigDecimal finalAmount = toWholeVnd(quote.totalAmount());
        BigDecimal depositAmount = finalAmount
                .multiply(new BigDecimal("30"))
                .divide(new BigDecimal("100"), 0, RoundingMode.HALF_UP);
        BigDecimal remainingAmount = finalAmount.subtract(depositAmount);

        String adminPaymentMethod = "COD";
        String approvalToken = requirePhotoPreview ? UUID.randomUUID().toString().replace("-", "") : null;

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(
                    """
                    INSERT INTO orders (
                        order_code, user_id, sender_name, sender_phone,
                        receiver_name, receiver_phone, shipping_address,
                        shipping_fee, delivery_time, is_anonymous,
                        card_message, banner_message, require_photo_preview,
                        total_amount, discount_amount, final_amount,
                        deposit_amount, remaining_amount,
                        payment_method, payment_status, deposit_status, status, approval_token
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    Statement.RETURN_GENERATED_KEYS
            );
            ps.setString(1, truncate(saved.getOrderCode(), 20));
            if (saved.getUserId() != null) {
                ps.setLong(2, saved.getUserId());
            } else {
                ps.setNull(2, Types.BIGINT);
            }
            ps.setString(3, truncate(saved.getBuyerName(), 100));
            ps.setString(4, truncate(saved.getBuyerPhone(), 15));
            ps.setString(5, truncate(saved.getRecipientName(), 100));
            ps.setString(6, truncate(saved.getRecipientPhone(), 15));
            ps.setString(7, fullAddress);
            ps.setBigDecimal(8, toWholeVnd(quote.shippingFee()));
            ps.setString(9, deliveryTimeStr);
            ps.setInt(10, saved.isAnonymous() ? 1 : 0);
            if (saved.getGreetingMessage() != null) {
                ps.setString(11, saved.getGreetingMessage());
            } else {
                ps.setNull(11, Types.VARCHAR);
            }
            if (bannerMessage != null) {
                ps.setString(12, truncate(bannerMessage, 255));
            } else {
                ps.setNull(12, Types.VARCHAR);
            }
            ps.setInt(13, requirePhotoPreview ? 1 : 0);
            ps.setBigDecimal(14, toWholeVnd(quote.subtotalAmount()));
            ps.setBigDecimal(15, toWholeVnd(quote.discountAmount()));
            ps.setBigDecimal(16, finalAmount);
            ps.setBigDecimal(17, depositAmount);
            ps.setBigDecimal(18, remainingAmount);
            ps.setString(19, adminPaymentMethod);
            ps.setString(20, "UNPAID");
            ps.setString(21, "UNPAID");
            ps.setString(22, "PENDING");
            if (approvalToken != null) {
                ps.setString(23, approvalToken);
            } else {
                ps.setNull(23, Types.VARCHAR);
            }
            return ps;
        }, keyHolder);

        Number generatedKey = keyHolder.getKey();
        if (generatedKey == null) {
            throw new IllegalStateException("Không lấy được ID đơn hàng sau khi lưu vào bảng orders.");
        }
        long adminOrderId = generatedKey.longValue();

        for (QuotedItemDto qi : quote.items()) {
            String safeVariant = truncate(
                    blankToNull(qi.variantName()) != null ? qi.variantName() : "Tiêu chuẩn",
                    50
            );
            jdbcTemplate.update(
                    """
                    INSERT INTO order_items (order_id, product_id, variant_name, quantity, price_at_purchase)
                    VALUES (?, ?, ?, ?, ?)
                    """,
                    adminOrderId,
                    qi.productId(),
                    safeVariant,
                    qi.quantity(),
                    toWholeVnd(qi.finalUnitPrice())
            );
        }
    }

    private LocalDateTime resolveDeliveryDateTime(LocalDate date,
                                                  String slotCode,
                                                  String slotLabel,
                                                  LocalDateTime nowVn) {
        if ("EXPRESS_90M".equalsIgnoreCase(slotCode) && date.equals(nowVn.toLocalDate())) {
            return nowVn.plusMinutes(90);
        }
        if (slotLabel != null) {
            Matcher m = TIME_PATTERN.matcher(slotLabel);
            if (m.find()) {
                int hour = Math.min(23, Math.max(0, Integer.parseInt(m.group(1))));
                int minute = Math.min(59, Math.max(0, Integer.parseInt(m.group(2))));
                return LocalDateTime.of(date, LocalTime.of(hour, minute));
            }
        }
        return LocalDateTime.of(date, LocalTime.of(9, 0));
    }

    private BigDecimal toWholeVnd(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(0, RoundingMode.HALF_UP);
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return null;
        String trimmed = s.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    private boolean existsInOrdersTable(String code) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM orders WHERE order_code = ?",
                Integer.class,
                code
        );
        return count != null && count > 0;
    }

    /**
     * Đọc tên, giá, trạng thái bán và tồn kho từ bảng products / product_variants (khớp schema flower_shop_db).
     */
    private AuthoritativeProduct resolveAuthoritativeProduct(Long productId, Long variantId) {
        if (productId == null) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "Sản phẩm thiếu mã định danh hợp lệ.");
        }

        if (variantId != null) {
            List<AuthoritativeProduct> variants = jdbcTemplate.query(
                    """
                    SELECT p.name,
                           COALESCE(NULLIF(v.size_name, ''), NULLIF(v.variant_name, ''), 'Tiêu chuẩn'),
                           COALESCE(NULLIF(v.image_url, ''), NULLIF(p.thumbnail_url, ''), ''),
                           COALESCE(NULLIF(v.sale_price, 0), NULLIF(v.price, 0),
                                    COALESCE(NULLIF(p.sale_price, 0), p.price) + COALESCE(v.extra_price, 0)),
                           CASE WHEN COALESCE(p.is_active, 1) = 1 AND COALESCE(v.is_active, 1) = 1 THEN 1 ELSE 0 END,
                           v.stock
                    FROM product_variants v
                    JOIN products p ON p.id = v.product_id
                    WHERE v.id = ? AND v.product_id = ?
                    """,
                    (rs, rowNum) -> {
                        BigDecimal price = rs.getBigDecimal(4);
                        Object rawStock = rs.getObject(6);
                        return new AuthoritativeProduct(
                                rs.getString(1),
                                rs.getString(2),
                                rs.getString(3),
                                price == null ? BigDecimal.ZERO : price,
                                rs.getInt(5) == 1,
                                rawStock == null ? null : ((Number) rawStock).intValue()
                        );
                    },
                    variantId, productId
            );
            if (!variants.isEmpty()) {
                return variants.get(0);
            }
            throw new CheckoutException(HttpStatus.BAD_REQUEST,
                    "Biến thể kích thước đã chọn không tồn tại cho sản phẩm ID " + productId + ".");
        }

        List<AuthoritativeProduct> products = jdbcTemplate.query(
                """
                SELECT name,
                       'Tiêu chuẩn',
                       COALESCE(NULLIF(thumbnail_url, ''), ''),
                       COALESCE(NULLIF(sale_price, 0), price),
                       CASE WHEN COALESCE(is_active, 1) = 1 THEN 1 ELSE 0 END,
                       stock
                FROM products
                WHERE id = ?
                """,
                (rs, rowNum) -> {
                    BigDecimal price = rs.getBigDecimal(4);
                    Object rawStock = rs.getObject(6);
                    return new AuthoritativeProduct(
                            rs.getString(1),
                            rs.getString(2),
                            rs.getString(3),
                            price == null ? BigDecimal.ZERO : price,
                            rs.getInt(5) == 1,
                            rawStock == null ? null : ((Number) rawStock).intValue()
                    );
                },
                productId
        );
        if (products.isEmpty()) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST,
                    "Sản phẩm ID " + productId + " không tồn tại hoặc đã bị gỡ.");
        }
        return products.get(0);
    }

    /**
     * Đọc giá quà tặng kèm từ bảng product_addons.
     */
    private AuthoritativeAddon resolveAuthoritativeAddon(Long addonId) {
        if (addonId == null) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "Quà tặng kèm thiếu mã định danh hợp lệ.");
        }
        List<AuthoritativeAddon> rows = jdbcTemplate.query(
                """
                SELECT id,
                       name,
                       price,
                       CASE WHEN COALESCE(is_active, 1) = 1 THEN 1 ELSE 0 END
                FROM product_addons
                WHERE id = ?
                """,
                (rs, rowNum) -> {
                    BigDecimal price = rs.getBigDecimal(3);
                    return new AuthoritativeAddon(
                            rs.getLong(1),
                            rs.getString(2),
                            price == null ? BigDecimal.ZERO : price,
                            rs.getInt(4) == 1
                    );
                },
                addonId
        );
        if (rows.isEmpty()) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST,
                    "Quà tặng kèm ID " + addonId + " không tồn tại hoặc đã ngừng bán.");
        }
        return rows.get(0);
    }

    /**
     * Xác thực mã giảm giá (tạm giữ 2 mã demo; sẽ nối bảng vouchers sau khi kiểm tra cấu trúc cột thật).
     */
    private VoucherPreviewResponse evaluateVoucherFromDb(String normalized, BigDecimal subtotal) {
        return switch (normalized) {
            case "DOFLORIST50" -> {
                if (subtotal.compareTo(BigDecimal.valueOf(500_000)) < 0) {
                    yield new VoucherPreviewResponse(false, normalized, BigDecimal.ZERO,
                            "Mã DOFLORIST50 áp dụng cho đơn tối thiểu 500.000đ.");
                }
                yield new VoucherPreviewResponse(true, normalized, BigDecimal.valueOf(50_000),
                        "Đã áp dụng giảm 50.000đ.");
            }
            case "HOATUOINE10" -> {
                BigDecimal disc = subtotal.multiply(BigDecimal.valueOf(0.10))
                        .min(BigDecimal.valueOf(100_000));
                yield new VoucherPreviewResponse(true, normalized, disc,
                        "Đã áp dụng giảm 10% (tối đa 100.000đ).");
            }
            default -> new VoucherPreviewResponse(false, normalized, BigDecimal.ZERO,
                    "Mã giảm giá không tồn tại hoặc đã hết hạn.");
        };
    }

    private String generateOrderCode(LocalDate date) {
        String datePart = date.format(DateTimeFormatter.ofPattern("yyMMdd"));
        for (int i = 0; i < 10; i++) {
            int rand = 1000 + RANDOM.nextInt(9000);
            String code = "DF" + datePart + "-" + rand;
            if (!orderRepo.existsByOrderCode(code) && !existsInOrdersTable(code)) {
                return code;
            }
        }
        return "DF" + datePart + "-" + System.currentTimeMillis() % 100000;
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    // ========= Chuyển đổi JSON thuần Java cho danh sách quà tặng kèm (không phụ thuộc Jackson) =========
    private String serializeAddons(List<QuotedAddonDto> addons) {
        if (addons == null || addons.isEmpty()) return null;
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < addons.size(); i++) {
            if (i > 0) sb.append(',');
            QuotedAddonDto a = addons.get(i);
            sb.append('{')
                    .append("\"id\":").append(a.id() == null ? "null" : a.id()).append(',')
                    .append("\"name\":\"").append(escapeJson(a.name())).append("\",")
                    .append("\"unitPrice\":").append(a.unitPrice() == null ? "0" : a.unitPrice().toPlainString()).append(',')
                    .append("\"quantity\":").append(a.quantity()).append(',')
                    .append("\"lineTotal\":").append(a.lineTotal() == null ? "0" : a.lineTotal().toPlainString())
                    .append('}');
        }
        sb.append(']');
        return sb.toString();
    }

    private String escapeJson(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    private List<QuotedAddonDto> parseAddons(String json) {
        if (json == null || json.isBlank()) return List.of();
        List<QuotedAddonDto> result = new ArrayList<>();
        try {
            String trimmed = json.trim();
            if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) return List.of();
            int i = 1;
            int n = trimmed.length() - 1;
            while (i < n) {
                while (i < n && trimmed.charAt(i) != '{') i++;
                if (i >= n) break;
                i++;
                Map<String, String> fields = new HashMap<>();
                while (i < n) {
                    i = skipWs(trimmed, i, n);
                    if (i < n && trimmed.charAt(i) == '}') {
                        i++;
                        break;
                    }
                    if (i < n && trimmed.charAt(i) == ',') {
                        i++;
                        continue;
                    }
                    if (i >= n || trimmed.charAt(i) != '"') break;
                    String[] keyRead = readJsonString(trimmed, i, n);
                    String key = keyRead[0];
                    i = skipWs(trimmed, Integer.parseInt(keyRead[1]), n);
                    if (i < n && trimmed.charAt(i) == ':') i++;
                    i = skipWs(trimmed, i, n);
                    String val;
                    if (i < n && trimmed.charAt(i) == '"') {
                        String[] valRead = readJsonString(trimmed, i, n);
                        val = valRead[0];
                        i = Integer.parseInt(valRead[1]);
                    } else {
                        int start = i;
                        while (i < n && trimmed.charAt(i) != ',' && trimmed.charAt(i) != '}') i++;
                        val = trimmed.substring(start, i).trim();
                        if ("null".equals(val)) val = null;
                    }
                    fields.put(key, val);
                }
                if (!fields.isEmpty()) {
                    Long id = fields.get("id") == null ? null : Long.parseLong(fields.get("id"));
                    String name = fields.get("name") == null ? "" : fields.get("name");
                    BigDecimal unitPrice = fields.get("unitPrice") == null ? BigDecimal.ZERO : new BigDecimal(fields.get("unitPrice"));
                    int quantity = fields.get("quantity") == null ? 1 : Integer.parseInt(fields.get("quantity"));
                    BigDecimal lineTotal = fields.get("lineTotal") == null ? BigDecimal.ZERO : new BigDecimal(fields.get("lineTotal"));
                    result.add(new QuotedAddonDto(id, name, unitPrice, quantity, lineTotal));
                }
            }
        } catch (Exception e) {
            return List.of();
        }
        return result;
    }

    private int skipWs(String s, int i, int n) {
        while (i < n && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    private String[] readJsonString(String s, int startQuoteIdx, int n) {
        StringBuilder sb = new StringBuilder();
        int i = startQuoteIdx + 1;
        while (i < n) {
            char c = s.charAt(i++);
            if (c == '\\' && i < n) {
                char esc = s.charAt(i++);
                switch (esc) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (i + 4 <= n) {
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                        }
                    }
                    default -> sb.append(esc);
                }
            } else if (c == '"') {
                break;
            } else {
                sb.append(c);
            }
        }
        return new String[]{sb.toString(), String.valueOf(i)};
    }

    private OrderResponse toResponse(GuestOrder o, String overrideOrderStatus, String overridePaymentStatus) {
        String estimatedNote = "EXPRESS_90M".equals(o.getDeliverySlotCode())
                ? "Dự kiến giao trong 90 phút kể từ lúc xác nhận"
                : "Giao trong khung " + o.getDeliverySlotLabel() + " ngày " + o.getDeliveryDate();

        List<OrderItemResponse> itemResponses = o.getItems().stream()
                .map(i -> new OrderItemResponse(
                        i.getProductId(),
                        i.getVariantId(),
                        i.getProductName(),
                        i.getVariantName(),
                        i.getImageUrl(),
                        i.getUnitPrice(),
                        i.getQuantity(),
                        i.getLineTotal(),
                        i.getGreetingMessage(),
                        i.getBannerText(),
                        parseAddons(i.getAddonsJson())
                ))
                .toList();

        return new OrderResponse(
                o.getOrderCode(),
                overrideOrderStatus != null ? overrideOrderStatus : o.getOrderStatus(),
                o.getPaymentMethod(),
                overridePaymentStatus != null ? overridePaymentStatus : o.getPaymentStatus(),
                o.getBuyerName(),
                CheckoutOtpService.maskPhone(o.getBuyerPhone()),
                o.getRecipientName(),
                o.getAddressDetail() + ", " + o.getDistrict() + ", Đà Nẵng",
                o.getDeliveryDate(),
                o.getDeliverySlotLabel(),
                o.isAnonymous(),
                o.getGreetingMessage(),
                o.getDeliveryNote(),
                o.getSubtotalAmount(),
                o.getShippingFee(),
                o.getShippingDistanceKm(),
                o.getDiscountAmount(),
                o.getVoucherCode(),
                o.getTotalAmount(),
                estimatedNote,
                o.getCreatedAt().toString(),
                itemResponses
        );
    }
}