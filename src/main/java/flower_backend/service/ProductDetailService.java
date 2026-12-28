package flower_backend.service;

import flower_backend.dto.productdetail.*;
import flower_backend.entity.*;
import flower_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductDetailService {

    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final ProductAddonRepository addonRepository;
    private final GreetingTemplateRepository greetingRepository;

    private static final int MAX_GREETING_LENGTH = 300;
    private static final int MAX_BANNER_LENGTH = 120;
    private static final int MAX_NOTE_LENGTH = 250;
    private static final int MAX_ADDONS_ALLOWED = 10;

    public ProductDetailResponse getProductDetail(Long productId) {
        if (productId == null || productId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã sản phẩm không hợp lệ.");
        }

        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mẫu hoa yêu cầu."));

        if (!getBool(product, "getIsActive", true)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Mẫu hoa này hiện đã ngừng kinh doanh.");
        }

        BigDecimal basePrice = getDecimal(product, "getPrice", getDecimal(product, "getSellingPrice", BigDecimal.ZERO));
        BigDecimal salePrice = getDecimal(product, "getSalePrice", getDecimal(product, "getDiscountPrice", null));

        BigDecimal effectiveBase = basePrice;
        BigDecimal originalBase = null;
        Integer discountPercent = null;

        if (salePrice != null && salePrice.compareTo(BigDecimal.ZERO) > 0 && salePrice.compareTo(basePrice) < 0) {
            effectiveBase = salePrice;
            originalBase = basePrice;
            discountPercent = basePrice.subtract(salePrice)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(basePrice, 0, RoundingMode.HALF_UP)
                    .intValue();
        }

        String mainImg = resolveProductImage(product);
        int productStock = getInt(product, "getStock", getInt(product, "getStockQuantity", 20));
        int prepMinutes = Math.max(15, getInt(product, "getPrepTimeMinutes", 45));
        int maxAllowed = Math.max(1, getInt(product, "getMaxOrderQuantity", 10));

        // Lấy danh sách kích thước (Tiêu chuẩn, Lớn, VIP) theo sort_order
        List<ProductVariant> rawVariants = variantRepository.findByProduct_IdAndIsActiveTrueOrderBySortOrderAsc(productId);
        List<SizeVariantDTO> variants = new ArrayList<>();

        if (rawVariants.isEmpty()) {
            variants.add(SizeVariantDTO.builder()
                    .id(0L)
                    .sizeCode("STD")
                    .sizeName("Tiêu chuẩn")
                    .description("Thiết kế tiêu chuẩn cân đối theo mẫu")
                    .extraPrice(BigDecimal.ZERO)
                    .finalPrice(effectiveBase)
                    .originalPrice(originalBase)
                    .imageUrl(mainImg)
                    .build());
        } else {
            for (ProductVariant v : rawVariants) {
                BigDecimal vPrice = v.getPrice() != null ? v.getPrice() : effectiveBase;
                BigDecimal vSale = v.getSalePrice();
                BigDecimal vFinal = (vSale != null && vSale.compareTo(BigDecimal.ZERO) > 0 && vSale.compareTo(vPrice) < 0)
                        ? vSale : vPrice;
                BigDecimal vOriginal = !vFinal.equals(vPrice) ? vPrice : null;
                BigDecimal diffFromBase = vFinal.subtract(effectiveBase).max(BigDecimal.ZERO);

                variants.add(SizeVariantDTO.builder()
                        .id(v.getId())
                        .sizeCode(v.getSkuSuffix() != null ? v.getSkuSuffix() : "STD")
                        .sizeName(v.getVariantName())
                        .description(v.getDescription())
                        .extraPrice(diffFromBase)
                        .finalPrice(vFinal)
                        .originalPrice(vOriginal)
                        .imageUrl(v.getImageUrl() != null && !v.getImageUrl().isBlank() ? v.getImageUrl() : mainImg)
                        .build());
            }
        }

        // Album ảnh (Ảnh chính + gallery + ảnh minh họa từng size)
        LinkedHashSet<String> albumSet = new LinkedHashSet<>();
        albumSet.add(mainImg);
        String rawGallery = getStr(product, "getGalleryImages", "");
        if (!rawGallery.isBlank()) {
            for (String url : rawGallery.split("[|,]")) {
                String trimmed = url.trim();
                if (!trimmed.isEmpty()) albumSet.add(trimmed);
            }
        }
        for (SizeVariantDTO v : variants) {
            if (v.getImageUrl() != null && !v.getImageUrl().isBlank()) {
                albumSet.add(v.getImageUrl());
            }
        }

        List<AddonItemDTO> addons = addonRepository.findByIsActiveTrueOrderByIdAsc().stream()
                .map(a -> AddonItemDTO.builder()
                        .id(a.getId())
                        .code(a.getCode())
                        .name(a.getName())
                        .categoryType(a.getCategoryType())
                        .price(a.getPrice())
                        .imageUrl(a.getImageUrl())
                        .description(a.getDescription())
                        .available(a.getStock() != null && a.getStock() > 0)
                        .build())
                .toList();

        List<GreetingTemplateDTO> templates = greetingRepository.findByIsActiveTrueOrderByIdAsc().stream()
                .map(g -> GreetingTemplateDTO.builder()
                        .id(g.getId())
                        .occasion(g.getOccasion())
                        .title(g.getTitle())
                        .content(g.getContent())
                        .build())
                .toList();

        boolean bestSeller = getBool(product, "getIsBestSeller", false);
        boolean isNew = getBool(product, "getIsNew", getBool(product, "getIsNewArrival", false));
        String badge = bestSeller ? "Bán chạy" : (isNew ? "Mới" : (originalBase != null ? "Ưu đãi" : null));

        String occasionName = "";
        try {
            Method m = product.getClass().getMethod("getCategory");
            Object cat = m.invoke(product);
            if (cat instanceof Category c) {
                occasionName = getStr(c, "getName", "");
            }
        } catch (Exception ignored) {
        }

        int totalAvailableStock = rawVariants.isEmpty()
                ? productStock
                : rawVariants.stream().mapToInt(v -> v.getStock() != null ? v.getStock() : 0).sum();
        boolean acceptingOrders = totalAvailableStock > 0;
        int maxOrderQty = Math.max(1, Math.min(totalAvailableStock, maxAllowed));

        String statusText = acceptingOrders
                ? "Đang nhận đơn • Thời gian chuẩn bị ~" + prepMinutes + " phút"
                : "Tạm ngừng nhận đơn (Hết hoa trong ngày)";

        return ProductDetailResponse.builder()
                .id(product.getId())
                .sku(getStr(product, "getSku", "DF-" + String.format("%03d", product.getId())))
                .name(getStr(product, "getName", "Mẫu hoa Do Florist"))
                .description(getStr(product, "getDescription", "Thiết kế hoa tươi thủ công tinh tế mỗi ngày tại Do Florist."))
                .mainImageUrl(mainImg)
                .albumImages(new ArrayList<>(albumSet))
                .basePrice(effectiveBase)
                .originalBasePrice(originalBase)
                .discountPercent(discountPercent)
                .badge(badge)
                .occasionName(occasionName)
                .style(getStr(product, "getStyle", "Bó hoa"))
                .flowerType(getStr(product, "getFlowerType", "Hoa hồng"))
                .colorTone(getStr(product, "getColorTone", "Hồng pastel"))
                .deliveryEstimate(getStr(product, "getDeliveryEstimate", "Giao hỏa tốc 90p"))
                .prepTimeMinutes(prepMinutes)
                .stockQuantity(totalAvailableStock)
                .maxOrderQuantity(maxOrderQty)
                .acceptingOrders(acceptingOrders)
                .orderStatusText(statusText)
                .variants(variants)
                .addons(addons)
                .greetingTemplates(templates)
                .build();
    }

    public CustomizedCartItemResponse validateAndCalculateCustomization(CustomizeCartRequest req) {
        if (req == null || req.getProductId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu thông tin sản phẩm cần đặt.");
        }

        Product product = productRepository.findById(req.getProductId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sản phẩm không tồn tại."));

        if (!getBool(product, "getIsActive", true)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sản phẩm này hiện ngừng nhận đơn.");
        }

        int maxAllowed = Math.max(1, getInt(product, "getMaxOrderQuantity", 10));
        int qty = req.getQuantity() != null ? req.getQuantity() : 1;

        BigDecimal basePrice = getDecimal(product, "getPrice", getDecimal(product, "getSellingPrice", BigDecimal.ZERO));
        BigDecimal salePrice = getDecimal(product, "getSalePrice", getDecimal(product, "getDiscountPrice", null));
        BigDecimal effectiveBase = (salePrice != null && salePrice.compareTo(BigDecimal.ZERO) > 0 && salePrice.compareTo(basePrice) < 0)
                ? salePrice : basePrice;

        final Long requestedVariantId = req.getVariantId();
        Long resolvedVariantId = requestedVariantId;
        String sizeName = "Tiêu chuẩn";
        String skuSuffix = "";
        BigDecimal flowerUnitPrice = effectiveBase;
        String chosenImage = resolveProductImage(product);
        int availableStock = getInt(product, "getStock", getInt(product, "getStockQuantity", 20));

        List<ProductVariant> variants = variantRepository.findByProduct_IdAndIsActiveTrueOrderBySortOrderAsc(product.getId());
        if (!variants.isEmpty()) {
            ProductVariant chosenVariant = variants.stream()
                    .filter(v -> Objects.equals(v.getId(), requestedVariantId))
                    .findFirst()
                    .orElse(variants.get(0));

            resolvedVariantId = chosenVariant.getId();
            sizeName = chosenVariant.getVariantName();
            skuSuffix = chosenVariant.getSkuSuffix() != null ? "-" + chosenVariant.getSkuSuffix() : "";
            availableStock = chosenVariant.getStock() != null ? chosenVariant.getStock() : 0;

            BigDecimal vPrice = chosenVariant.getPrice() != null ? chosenVariant.getPrice() : effectiveBase;
            BigDecimal vSale = chosenVariant.getSalePrice();
            flowerUnitPrice = (vSale != null && vSale.compareTo(BigDecimal.ZERO) > 0 && vSale.compareTo(vPrice) < 0)
                    ? vSale : vPrice;

            if (chosenVariant.getImageUrl() != null && !chosenVariant.getImageUrl().isBlank()) {
                chosenImage = chosenVariant.getImageUrl();
            }
        }

        if (availableStock <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Kích thước \"" + sizeName + "\" hiện đã hết hoa trong ngày.");
        }
        if (qty < 1 || qty > availableStock || qty > maxAllowed) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Số lượng đặt hợp lệ từ 1 đến " + Math.min(availableStock, maxAllowed) + " sản phẩm.");
        }

        List<AddonItemDTO> validAddons = new ArrayList<>();
        BigDecimal addonsUnitTotal = BigDecimal.ZERO;

        if (req.getAddonIds() != null && !req.getAddonIds().isEmpty()) {
            List<Long> uniqueIds = req.getAddonIds().stream()
                    .filter(Objects::nonNull)
                    .distinct()
                    .limit(MAX_ADDONS_ALLOWED)
                    .toList();

            List<ProductAddon> dbAddons = addonRepository.findAllById(uniqueIds);
            for (ProductAddon addon : dbAddons) {
                if (!Boolean.TRUE.equals(addon.getIsActive())) continue;
                int addonStock = addon.getStock() != null ? addon.getStock() : 0;
                if (addonStock < qty) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Sản phẩm mua kèm \"" + addon.getName() + "\" không đủ số lượng (" + addonStock + " có sẵn).");
                }
                addonsUnitTotal = addonsUnitTotal.add(addon.getPrice());
                validAddons.add(AddonItemDTO.builder()
                        .id(addon.getId())
                        .code(addon.getCode())
                        .name(addon.getName())
                        .categoryType(addon.getCategoryType())
                        .price(addon.getPrice())
                        .imageUrl(addon.getImageUrl())
                        .available(true)
                        .build());
            }
        }

        String safeGreeting = sanitizeUserText(req.getGreetingMessage(), MAX_GREETING_LENGTH);
        String safeBanner = sanitizeUserText(req.getBannerText(), MAX_BANNER_LENGTH);
        String safeNote = sanitizeUserText(req.getPrivateNote(), MAX_NOTE_LENGTH);
        boolean anonymous = Boolean.TRUE.equals(req.getAnonymousGift());
        boolean photoApproval = Boolean.TRUE.equals(req.getRequirePhotoApproval());

        BigDecimal unitTotal = flowerUnitPrice.add(addonsUnitTotal);
        BigDecimal lineTotal = unitTotal.multiply(BigDecimal.valueOf(qty));

        String baseSku = getStr(product, "getSku", "DF-" + String.format("%03d", product.getId()));
        String customKey = product.getId() + "-" + (resolvedVariantId != null ? resolvedVariantId : 0)
                + "-" + Objects.hash(validAddons.stream().map(AddonItemDTO::getId).toList(),
                safeGreeting, safeBanner, safeNote, anonymous, photoApproval);

        return CustomizedCartItemResponse.builder()
                .cartItemKey(customKey)
                .productId(product.getId())
                .sku(baseSku + skuSuffix)
                .productName(getStr(product, "getName", "Mẫu hoa Do Florist"))
                .variantId(resolvedVariantId)
                .sizeName(sizeName)
                .imageUrl(chosenImage)
                .quantity(qty)
                .flowerUnitPrice(flowerUnitPrice)
                .addonsUnitPrice(addonsUnitTotal)
                .unitTotalPrice(unitTotal)
                .lineTotalPrice(lineTotal)
                .selectedAddons(validAddons)
                .greetingMessage(safeGreeting)
                .bannerText(safeBanner)
                .privateNote(safeNote)
                .anonymousGift(anonymous)
                .requirePhotoApproval(photoApproval)
                .prepTimeMinutes(Math.max(15, getInt(product, "getPrepTimeMinutes", 45)))
                .deliveryEstimate(getStr(product, "getDeliveryEstimate", "Giao hỏa tốc 90p"))
                .build();
    }

    private String sanitizeUserText(String raw, int maxLen) {
        if (raw == null) return "";
        String cleaned = raw.replaceAll("<[^>]*>", "")
                .replaceAll("[<>\\\\`]", "")
                .replaceAll("\\p{Cntrl}&&[^\n\t]", "")
                .trim();
        return cleaned.length() > maxLen ? cleaned.substring(0, maxLen) : cleaned;
    }

    private String resolveProductImage(Product p) {
        return getStr(p, "getImageUrl",
                getStr(p, "getThumbnailUrl",
                        getStr(p, "getImage",
                                getStr(p, "getImgUrl", "/img/bouquet-login.jpg"))));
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
}