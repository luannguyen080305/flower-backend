package flower_backend.service;

import flower_backend.dto.cart.CartPreviewRequest;
import flower_backend.dto.cart.CartPreviewResponse;
import flower_backend.dto.cart.CartPreviewResponse.AvailableVoucherDTO;
import flower_backend.dto.cart.CartPreviewResponse.VerifiedCartItemDTO;
import flower_backend.dto.productdetail.AddonItemDTO;
import flower_backend.entity.Product;
import flower_backend.entity.ProductAddon;
import flower_backend.entity.ProductVariant;
import flower_backend.repository.ProductAddonRepository;
import flower_backend.repository.ProductRepository;
import flower_backend.repository.ProductVariantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class CartService {

    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final ProductAddonRepository addonRepository;
    private final JdbcTemplate jdbcTemplate;

    private static final BigDecimal FREE_SHIP_THRESHOLD = BigDecimal.valueOf(600_000);
    private static final int MAX_ADDONS_ALLOWED = 10;

    public CartPreviewResponse previewCart(CartPreviewRequest req) {
        List<CartPreviewRequest.CartItemInput> rawItems =
                (req != null && req.getItems() != null) ? req.getItems() : Collections.emptyList();

        List<VerifiedCartItemDTO> verifiedItems = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        int totalQty = 0;
        boolean hasStockIssue = false;

        for (CartPreviewRequest.CartItemInput input : rawItems) {
            if (input == null || input.getProductId() == null) continue;

            Optional<Product> productOpt = productRepository.findById(input.getProductId());
            if (productOpt.isEmpty()) continue;

            Product product = productOpt.get();
            boolean productActive = getBool(product, "getIsActive", true);

            BigDecimal basePrice = getDecimal(product, "getPrice", getDecimal(product, "getSellingPrice", BigDecimal.ZERO));
            BigDecimal salePrice = getDecimal(product, "getSalePrice", getDecimal(product, "getDiscountPrice", null));
            BigDecimal effectiveBase = (salePrice != null && salePrice.compareTo(BigDecimal.ZERO) > 0 && salePrice.compareTo(basePrice) < 0)
                    ? salePrice : basePrice;

            Long resolvedVariantId = input.getVariantId();
            String sizeName = "Tiêu chuẩn";
            String skuSuffix = "";
            BigDecimal flowerUnitPrice = effectiveBase;
            String chosenImage = resolveProductImage(product);
            int availableStock = getInt(product, "getStock", getInt(product, "getStockQuantity", 20));

            List<ProductVariant> variants = variantRepository.findByProduct_IdAndIsActiveTrueOrderBySortOrderAsc(product.getId());
            if (!variants.isEmpty()) {
                final Long targetVarId = input.getVariantId();
                ProductVariant chosenVariant = variants.stream()
                        .filter(v -> Objects.equals(v.getId(), targetVarId))
                        .findFirst()
                        .orElse(variants.get(0));

                resolvedVariantId = chosenVariant.getId();
                sizeName = chosenVariant.getVariantName();
                skuSuffix = chosenVariant.getSkuSuffix() != null && !chosenVariant.getSkuSuffix().isBlank()
                        ? "-" + chosenVariant.getSkuSuffix() : "";
                availableStock = chosenVariant.getStock() != null ? chosenVariant.getStock() : 0;

                BigDecimal vPrice = chosenVariant.getPrice() != null ? chosenVariant.getPrice() : effectiveBase;
                BigDecimal vSale = chosenVariant.getSalePrice();
                flowerUnitPrice = (vSale != null && vSale.compareTo(BigDecimal.ZERO) > 0 && vSale.compareTo(vPrice) < 0)
                        ? vSale : vPrice;

                if (chosenVariant.getImageUrl() != null && !chosenVariant.getImageUrl().isBlank()) {
                    chosenImage = chosenVariant.getImageUrl();
                }
            }

            int requestedQty = Math.max(1, input.getQuantity() != null ? input.getQuantity() : 1);
            int maxOrderAllowed = Math.max(1, getInt(product, "getMaxOrderQuantity", 10));
            int effectiveMaxStock = Math.min(availableStock, maxOrderAllowed);

            List<AddonItemDTO> verifiedAddons = new ArrayList<>();
            BigDecimal addonsUnitTotal = BigDecimal.ZERO;
            String addonStockIssueMsg = null;

            if (input.getAddonIds() != null && !input.getAddonIds().isEmpty()) {
                List<Long> uniqueIds = input.getAddonIds().stream()
                        .filter(Objects::nonNull)
                        .distinct()
                        .limit(MAX_ADDONS_ALLOWED)
                        .toList();

                List<ProductAddon> dbAddons = addonRepository.findAllById(uniqueIds);
                for (ProductAddon addon : dbAddons) {
                    if (!Boolean.TRUE.equals(addon.getIsActive())) continue;
                    int addonStock = addon.getStock() != null ? addon.getStock() : 0;
                    if (addonStock < requestedQty && addonStockIssueMsg == null) {
                        addonStockIssueMsg = "Quà kèm \"" + addon.getName() + "\" chỉ còn " + addonStock + " sản phẩm.";
                    }
                    addonsUnitTotal = addonsUnitTotal.add(addon.getPrice());
                    verifiedAddons.add(AddonItemDTO.builder()
                            .id(addon.getId())
                            .code(addon.getCode())
                            .name(addon.getName())
                            .categoryType(addon.getCategoryType())
                            .price(addon.getPrice())
                            .imageUrl(addon.getImageUrl())
                            .available(addonStock > 0)
                            .build());
                }
            }

            boolean itemInStock = productActive && effectiveMaxStock > 0 && addonStockIssueMsg == null;
            String stockWarning = null;
            if (!productActive || effectiveMaxStock <= 0) {
                stockWarning = "Mẫu hoa hoặc kích thước này tạm hết hàng trong ngày.";
                hasStockIssue = true;
            } else if (requestedQty > effectiveMaxStock) {
                stockWarning = "Chỉ còn tối đa " + effectiveMaxStock + " sản phẩm có thể đặt.";
                hasStockIssue = true;
            } else if (addonStockIssueMsg != null) {
                stockWarning = addonStockIssueMsg;
                hasStockIssue = true;
            }

            String safeGreeting = sanitizeText(input.getGreetingMessage(), 300);
            String safeBanner = sanitizeText(input.getBannerText(), 120);
            String safeNote = sanitizeText(input.getPrivateNote(), 250);
            boolean anonymous = Boolean.TRUE.equals(input.getAnonymousGift());
            boolean photoApproval = Boolean.TRUE.equals(input.getRequirePhotoApproval());

            BigDecimal unitTotal = flowerUnitPrice.add(addonsUnitTotal);
            BigDecimal lineTotal = unitTotal.multiply(BigDecimal.valueOf(requestedQty));

            subtotal = subtotal.add(lineTotal);
            totalQty += requestedQty;

            String baseSku = getStr(product, "getSku", "DF-" + String.format("%03d", product.getId()));
            String itemKey = (input.getCartItemKey() != null && !input.getCartItemKey().isBlank())
                    ? input.getCartItemKey()
                    : product.getId() + "-" + (resolvedVariantId != null ? resolvedVariantId : 0);

            verifiedItems.add(VerifiedCartItemDTO.builder()
                    .cartItemKey(itemKey)
                    .productId(product.getId())
                    .sku(baseSku + skuSuffix)
                    .productName(getStr(product, "getName", "Mẫu hoa Do Florist"))
                    .variantId(resolvedVariantId)
                    .sizeName(sizeName)
                    .imageUrl(chosenImage)
                    .quantity(requestedQty)
                    .availableStock(effectiveMaxStock)
                    .inStock(itemInStock && requestedQty <= effectiveMaxStock)
                    .stockWarning(stockWarning)
                    .flowerUnitPrice(flowerUnitPrice)
                    .addonsUnitPrice(addonsUnitTotal)
                    .unitTotalPrice(unitTotal)
                    .lineTotalPrice(lineTotal)
                    .selectedAddons(verifiedAddons)
                    .greetingMessage(safeGreeting)
                    .bannerText(safeBanner)
                    .privateNote(safeNote)
                    .anonymousGift(anonymous)
                    .requirePhotoApproval(photoApproval)
                    .build());
        }

        VoucherEvalResult voucherResult = evaluateVoucher(
                req != null ? req.getVoucherCode() : null,
                subtotal
        );

        BigDecimal afterDiscount = subtotal.subtract(voucherResult.discountAmount).max(BigDecimal.ZERO);
        ShippingEstimate shipping = estimateShipping(req != null ? req.getDistrict() : null, afterDiscount);
        BigDecimal finalTotal = afterDiscount.add(shipping.fee);

        return CartPreviewResponse.builder()
                .items(verifiedItems)
                .totalQuantity(totalQty)
                .subtotal(subtotal)
                .discountAmount(voucherResult.discountAmount)
                .estimatedShippingFee(shipping.fee)
                .finalTotal(finalTotal)
                .appliedVoucherCode(voucherResult.appliedCode)
                .voucherValid(voucherResult.valid)
                .voucherMessage(voucherResult.message)
                .shippingNote(shipping.note)
                .hasStockIssue(hasStockIssue)
                .availableVouchers(fetchActiveVouchers())
                .build();
    }

    // ==================== ĐỌC BẢNG VOUCHERS AN TOÀN ====================

    private record VoucherEvalResult(boolean valid, String appliedCode, BigDecimal discountAmount, String message) {}

    private record VoucherRow(Map<String, Object> cols) {
        Object get(String... candidates) {
            for (String key : candidates) {
                for (Map.Entry<String, Object> entry : cols.entrySet()) {
                    if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key) && entry.getValue() != null) {
                        return entry.getValue();
                    }
                }
            }
            return null;
        }
    }

    private List<VoucherRow> loadAllVoucherRows() {
        try {
            return jdbcTemplate.queryForList("SELECT * FROM vouchers")
                    .stream()
                    .map(VoucherRow::new)
                    .toList();
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private VoucherEvalResult evaluateVoucher(String rawCode, BigDecimal subtotal) {
        if (rawCode == null || rawCode.trim().isEmpty()) {
            return new VoucherEvalResult(false, "", BigDecimal.ZERO, null);
        }
        String code = rawCode.trim().toUpperCase(Locale.ROOT);
        if (subtotal.compareTo(BigDecimal.ZERO) <= 0) {
            return new VoucherEvalResult(false, code, BigDecimal.ZERO, "Giỏ hàng trống, chưa thể áp dụng mã giảm giá.");
        }

        Optional<VoucherRow> foundOpt = loadAllVoucherRows().stream()
                .filter(r -> {
                    Object c = r.get("code", "voucher_code");
                    return c != null && c.toString().trim().equalsIgnoreCase(code);
                })
                .findFirst();

        if (foundOpt.isEmpty()) {
            return new VoucherEvalResult(false, code, BigDecimal.ZERO, "Mã giảm giá \"" + code + "\" không tồn tại.");
        }

        VoucherRow r = foundOpt.get();
        String discountType = String.valueOf(r.get("discount_type", "type")).toUpperCase(Locale.ROOT);
        BigDecimal discountValue = toBigDecimal(r.get("discount_value", "value", "discount_amount"), BigDecimal.ZERO);
        BigDecimal maxDiscount = toBigDecimal(r.get("max_discount_amount", "max_discount_value", "max_discount"), null);
        BigDecimal minOrder = toBigDecimal(r.get("min_order_amount", "min_order_value", "min_amount", "min_spend"), BigDecimal.ZERO);

        Object limitObj = r.get("usage_limit", "max_usage", "quantity");
        Integer usageLimit = limitObj instanceof Number n ? n.intValue() : null;
        Object usedObj = r.get("used_count", "used");
        int usedCount = usedObj instanceof Number n ? n.intValue() : 0;

        LocalDateTime startDate = toLocalDateTime(r.get("start_date", "valid_from", "started_at"));
        LocalDateTime endDate = toLocalDateTime(r.get("end_date", "expired_at", "valid_to", "expiry_date"));

        Object activeObj = r.get("is_active", "active");
        boolean active = activeObj == null || Boolean.TRUE.equals(activeObj)
                || (activeObj instanceof Number n && n.intValue() == 1);

        LocalDateTime now = LocalDateTime.now();
        if (!active) {
            return new VoucherEvalResult(false, code, BigDecimal.ZERO, "Mã giảm giá này hiện đã tạm ngừng.");
        }
        if (startDate != null && now.isBefore(startDate)) {
            return new VoucherEvalResult(false, code, BigDecimal.ZERO, "Mã giảm giá chưa đến thời gian áp dụng.");
        }
        if (endDate != null && now.isAfter(endDate)) {
            return new VoucherEvalResult(false, code, BigDecimal.ZERO, "Mã giảm giá \"" + code + "\" đã hết hạn.");
        }
        if (usageLimit != null && usageLimit > 0 && usedCount >= usageLimit) {
            return new VoucherEvalResult(false, code, BigDecimal.ZERO, "Mã giảm giá đã hết lượt sử dụng.");
        }
        if (minOrder != null && subtotal.compareTo(minOrder) < 0) {
            return new VoucherEvalResult(false, code, BigDecimal.ZERO,
                    "Đơn tối thiểu " + String.format("%,dđ", minOrder.longValue()).replace(',', '.') + " để dùng mã này.");
        }

        BigDecimal discount;
        if (discountType.contains("PERCENT")) {
            discount = subtotal.multiply(discountValue)
                    .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
            if (maxDiscount != null && maxDiscount.compareTo(BigDecimal.ZERO) > 0 && discount.compareTo(maxDiscount) > 0) {
                discount = maxDiscount;
            }
        } else {
            discount = discountValue;
        }
        discount = discount.min(subtotal).max(BigDecimal.ZERO);

        return new VoucherEvalResult(
                true,
                code,
                discount,
                "Đã áp dụng mã " + code + " (-" + String.format("%,dđ", discount.longValue()).replace(',', '.') + ")"
        );
    }

    private List<AvailableVoucherDTO> fetchActiveVouchers() {
        List<AvailableVoucherDTO> result = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (VoucherRow r : loadAllVoucherRows()) {
            Object activeObj = r.get("is_active", "active");
            boolean active = activeObj == null || Boolean.TRUE.equals(activeObj)
                    || (activeObj instanceof Number n && n.intValue() == 1);
            if (!active) continue;

            LocalDateTime endDate = toLocalDateTime(r.get("end_date", "expired_at", "valid_to", "expiry_date"));
            if (endDate != null && now.isAfter(endDate)) continue;

            Object codeObj = r.get("code", "voucher_code");
            if (codeObj == null) continue;

            String code = codeObj.toString();
            String type = String.valueOf(r.get("discount_type", "type")).toUpperCase(Locale.ROOT);
            BigDecimal val = toBigDecimal(r.get("discount_value", "value", "discount_amount"), BigDecimal.ZERO);
            BigDecimal maxD = toBigDecimal(r.get("max_discount_amount", "max_discount_value", "max_discount"), null);
            BigDecimal minOrd = toBigDecimal(r.get("min_order_amount", "min_order_value", "min_amount", "min_spend"), BigDecimal.ZERO);

            String desc = type.contains("PERCENT")
                    ? "Giảm " + val.stripTrailingZeros().toPlainString() + "%"
                    + (maxD != null && maxD.compareTo(BigDecimal.ZERO) > 0
                    ? " (tối đa " + String.format("%,dđ", maxD.longValue()).replace(',', '.') + ")" : "")
                    : "Giảm trực tiếp " + String.format("%,dđ", val.longValue()).replace(',', '.');

            result.add(AvailableVoucherDTO.builder()
                    .code(code)
                    .description(desc)
                    .minOrderAmount(minOrd)
                    .build());

            if (result.size() >= 6) break;
        }
        return result;
    }

    // ==================== ƯỚC TÍNH PHÍ GIAO HÀNG ĐÀ NẴNG ====================

    private record ShippingEstimate(BigDecimal fee, String note) {}

    private ShippingEstimate estimateShipping(String district, BigDecimal orderValue) {
        if (orderValue.compareTo(BigDecimal.ZERO) <= 0) {
            return new ShippingEstimate(BigDecimal.ZERO, "Chưa có sản phẩm trong giỏ.");
        }
        if (orderValue.compareTo(FREE_SHIP_THRESHOLD) >= 0) {
            return new ShippingEstimate(BigDecimal.ZERO, "Miễn phí giao hàng hỏa tốc (Đơn từ 600.000đ).");
        }

        String d = district != null ? district.trim().toLowerCase(Locale.ROOT) : "hải châu";
        BigDecimal fee = switch (d) {
            case "sơn trà", "hải châu", "thanh khê" -> BigDecimal.valueOf(20_000);
            case "ngũ hành sơn", "cẩm lệ", "liên chiểu" -> BigDecimal.valueOf(30_000);
            case "hòa vang" -> BigDecimal.valueOf(45_000);
            default -> BigDecimal.valueOf(25_000);
        };

        BigDecimal remainingForFree = FREE_SHIP_THRESHOLD.subtract(orderValue);
        String note = "Mua thêm " + String.format("%,dđ", remainingForFree.longValue()).replace(',', '.') + " để được Miễn phí vận chuyển.";
        return new ShippingEstimate(fee, note);
    }

    // ==================== HELPERS ====================

    private String sanitizeText(String raw, int maxLen) {
        if (raw == null) return "";
        String cleaned = raw.replaceAll("<[^>]*>", "")
                .replaceAll("[<>\\\\`]", "")
                .replaceAll("\\p{Cntrl}&&[^\n\t]", "")
                .trim();
        return cleaned.length() > maxLen ? cleaned.substring(0, maxLen) : cleaned;
    }

    private String resolveProductImage(Product p) {
        return getStr(p, "getThumbnailUrl",
                getStr(p, "getImageUrl",
                        getStr(p, "getImage",
                                getStr(p, "getImgUrl", ""))));
    }

    private String getStr(Object obj, String method, String fallback) {
        try {
            Object val = obj.getClass().getMethod(method).invoke(obj);
            return val != null && !val.toString().isBlank() ? val.toString() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private Integer getInt(Object obj, String method, int fallback) {
        try {
            Object val = obj.getClass().getMethod(method).invoke(obj);
            return val instanceof Number n ? n.intValue() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private BigDecimal getDecimal(Object obj, String method, BigDecimal fallback) {
        try {
            Object val = obj.getClass().getMethod(method).invoke(obj);
            return val instanceof BigDecimal bd ? bd : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private Boolean getBool(Object obj, String method, boolean fallback) {
        try {
            Object val = obj.getClass().getMethod(method).invoke(obj);
            return val instanceof Boolean b ? b : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private BigDecimal toBigDecimal(Object val, BigDecimal fallback) {
        if (val == null) return fallback;
        if (val instanceof BigDecimal bd) return bd;
        if (val instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        try {
            return new BigDecimal(val.toString());
        } catch (Exception e) {
            return fallback;
        }
    }

    private LocalDateTime toLocalDateTime(Object val) {
        if (val instanceof Timestamp ts) return ts.toLocalDateTime();
        if (val instanceof LocalDateTime ldt) return ldt;
        return null;
    }
}