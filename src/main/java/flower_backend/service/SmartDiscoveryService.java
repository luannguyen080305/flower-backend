package flower_backend.service;

import flower_backend.dto.discovery.*;
import flower_backend.entity.Category;
import flower_backend.entity.Product;
import flower_backend.repository.CategoryRepository;
import flower_backend.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SmartDiscoveryService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;

    private static final int MAX_KEYWORD_LENGTH = 100;
    private static final int MAX_FILTER_LENGTH = 60;
    private static final int MAX_PAGE_SIZE = 48;
    private static final int MAX_INSTANT_RESULTS = 6;
    private static final BigDecimal MAX_ALLOWED_PRICE = new BigDecimal("500000000");

    // 1. Metadata cho Mega Menu & Bộ lọc bên trái
    public DiscoveryFiltersResponse getDiscoveryMetadata() {
        List<DiscoveryFiltersResponse.OccasionOption> occasions = categoryRepository.findAll().stream()
                .filter(c -> getBool(c, "getIsActive", true))
                .map(c -> new DiscoveryFiltersResponse.OccasionOption(
                        getLong(c, "getId"),
                        getStr(c, "getName", ""),
                        getStr(c, "getSlug", "")
                ))
                .toList();

        List<String> styles = List.of("Bó hoa", "Giỏ hoa", "Hộp hoa", "Lẵng hoa", "Bình hoa");
        List<String> flowerTypes = List.of("Hoa hồng", "Hướng dương", "Cẩm tú cầu", "Tulip", "Lan hồ điệp");

        List<DiscoveryFiltersResponse.ColorToneOption> colorTones = List.of(
                new DiscoveryFiltersResponse.ColorToneOption("Hồng pastel", "#F2B5C4"),
                new DiscoveryFiltersResponse.ColorToneOption("Đỏ quyến rũ", "#B8333A"),
                new DiscoveryFiltersResponse.ColorToneOption("Vàng rực rỡ", "#E5A93B"),
                new DiscoveryFiltersResponse.ColorToneOption("Trắng tinh khôi", "#F8F6F0"),
                new DiscoveryFiltersResponse.ColorToneOption("Xanh thanh mát", "#7CA5C4")
        );

        return DiscoveryFiltersResponse.builder()
                .occasions(occasions)
                .styles(styles)
                .flowerTypes(flowerTypes)
                .colorTones(colorTones)
                .build();
    }

    // 2. Instant Search (AJAX dưới ô tìm kiếm)
    public List<InstantSearchItemDTO> instantSearch(String rawKeyword) {
        String keyword = sanitizeKeyword(rawKeyword);
        if (keyword.isEmpty()) {
            return List.of();
        }
        String normalizedKw = normalizeText(keyword);

        return productRepository.findAll().stream()
                .filter(p -> getBool(p, "getIsActive", true))
                .filter(p -> matchesKeyword(p, normalizedKw))
                .limit(MAX_INSTANT_RESULTS)
                .map(p -> {
                    DiscoveryProductDTO dto = toProductDTO(p);
                    return InstantSearchItemDTO.builder()
                            .id(dto.getId())
                            .sku(dto.getSku())
                            .name(dto.getName())
                            .imageUrl(dto.getImageUrl())
                            .price(dto.getPrice())
                            .originalPrice(dto.getOriginalPrice())
                            .deliveryEstimate(dto.getDeliveryEstimate())
                            .inStock(dto.isInStock())
                            .build();
                })
                .toList();
    }

    // 3. Danh sách sản phẩm có Lọc, Tìm kiếm, Sắp xếp & Phân trang
    public DiscoveryPageResponse discoverProducts(
            String rawKeyword,
            String rawOccasion,
            String rawStyle,
            String rawFlowerType,
            String rawColorTone,
            BigDecimal rawMinPrice,
            BigDecimal rawMaxPrice,
            Boolean onlyInStock,
            Boolean onlyPromo,
            Boolean expressOnly,
            String rawSort,
            Integer rawPage,
            Integer rawSize
    ) {
        // Làm sạch & giới hạn tham số đầu vào
        String keyword = normalizeText(sanitizeKeyword(rawKeyword));
        String occasion = sanitizeFilter(rawOccasion).toLowerCase(Locale.ROOT);
        String style = sanitizeFilter(rawStyle);
        String flowerType = sanitizeFilter(rawFlowerType);
        String colorTone = sanitizeFilter(rawColorTone);

        BigDecimal minPrice = sanitizePrice(rawMinPrice);
        BigDecimal maxPrice = sanitizePrice(rawMaxPrice);
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            BigDecimal tmp = minPrice;
            minPrice = maxPrice;
            maxPrice = tmp;
        }

        int page = (rawPage == null || rawPage < 0) ? 0 : Math.min(rawPage, 1000);
        int size = (rawSize == null || rawSize < 1) ? 12 : Math.min(rawSize, MAX_PAGE_SIZE);
        String sort = sanitizeSort(rawSort);

        final BigDecimal finalMin = minPrice;
        final BigDecimal finalMax = maxPrice;

        List<DiscoveryProductDTO> filtered = productRepository.findAll().stream()
                .filter(p -> getBool(p, "getIsActive", true))
                .filter(p -> keyword.isEmpty() || matchesKeyword(p, keyword))
                .map(this::toProductDTO)
                .filter(dto -> occasion.isEmpty() || occasion.equalsIgnoreCase(dto.getOccasionSlug()))
                .filter(dto -> style.isEmpty() || style.equalsIgnoreCase(dto.getStyle()))
                .filter(dto -> flowerType.isEmpty() || flowerType.equalsIgnoreCase(dto.getFlowerType()))
                .filter(dto -> colorTone.isEmpty() || colorTone.equalsIgnoreCase(dto.getColorTone()))
                .filter(dto -> finalMin == null || dto.getPrice().compareTo(finalMin) >= 0)
                .filter(dto -> finalMax == null || dto.getPrice().compareTo(finalMax) <= 0)
                .filter(dto -> !Boolean.TRUE.equals(onlyInStock) || dto.isInStock())
                .filter(dto -> !Boolean.TRUE.equals(onlyPromo) || dto.getOriginalPrice() != null)
                .filter(dto -> !Boolean.TRUE.equals(expressOnly)
                        || dto.getDeliveryEstimate().toLowerCase(Locale.ROOT).contains("90p"))
                .collect(Collectors.toList());

        // Sắp xếp theo danh sách trắng hợp lệ
        switch (sort) {
            case "price_asc" -> filtered.sort(Comparator.comparing(DiscoveryProductDTO::getPrice));
            case "price_desc" -> filtered.sort(Comparator.comparing(DiscoveryProductDTO::getPrice).reversed());
            case "newest" -> filtered.sort(Comparator.comparing(DiscoveryProductDTO::getId).reversed());
            default -> filtered.sort((a, b) -> {
                int scoreA = "Bán chạy".equals(a.getBadge()) ? 2 : ("Ưu đãi".equals(a.getBadge()) ? 1 : 0);
                int scoreB = "Bán chạy".equals(b.getBadge()) ? 2 : ("Ưu đãi".equals(b.getBadge()) ? 1 : 0);
                if (scoreB != scoreA) return Integer.compare(scoreB, scoreA);
                return Long.compare(b.getId(), a.getId());
            });
        }

        long totalItems = filtered.size();
        int totalPages = (int) Math.ceil((double) totalItems / size);
        int fromIndex = Math.min(page * size, filtered.size());
        int toIndex = Math.min(fromIndex + size, filtered.size());
        List<DiscoveryProductDTO> pageItems = filtered.subList(fromIndex, toIndex);

        return DiscoveryPageResponse.builder()
                .items(pageItems)
                .page(page)
                .size(size)
                .totalItems(totalItems)
                .totalPages(totalPages)
                .build();
    }

    private boolean matchesKeyword(Product p, String normalizedKw) {
        String name = normalizeText(getStr(p, "getName", ""));
        String sku = normalizeText(getStr(p, "getSku", getStr(p, "getCode", "")));
        String desc = normalizeText(getStr(p, "getDescription", ""));
        String flower = normalizeText(getStr(p, "getFlowerType", ""));
        String style = normalizeText(getStr(p, "getStyle", ""));
        return name.contains(normalizedKw)
                || sku.contains(normalizedKw)
                || flower.contains(normalizedKw)
                || style.contains(normalizedKw)
                || desc.contains(normalizedKw);
    }

    private DiscoveryProductDTO toProductDTO(Product p) {
        Long id = getLong(p, "getId");
        String name = getStr(p, "getName", "Mẫu hoa Do Florist");
        String sku = getStr(p, "getSku", "DF-" + String.format("%03d", id != null ? id : 1));
        String imageUrl = getStr(p, "getImageUrl",
                getStr(p, "getThumbnailUrl",
                        getStr(p, "getImage",
                                getStr(p, "getImgUrl", "/img/bouquet-login.jpg"))));

        BigDecimal basePrice = getDecimal(p, "getPrice", getDecimal(p, "getSellingPrice", BigDecimal.ZERO));
        BigDecimal salePrice = getDecimal(p, "getSalePrice", getDecimal(p, "getDiscountPrice", null));

        BigDecimal finalPrice = basePrice;
        BigDecimal originalPrice = null;
        Integer discountPercent = null;

        if (salePrice != null && salePrice.compareTo(BigDecimal.ZERO) > 0 && salePrice.compareTo(basePrice) < 0) {
            finalPrice = salePrice;
            originalPrice = basePrice;
            discountPercent = basePrice.subtract(salePrice)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(basePrice, 0, RoundingMode.HALF_UP)
                    .intValue();
        }

        boolean bestSeller = getBool(p, "getIsBestSeller", false);
        boolean isNew = getBool(p, "getIsNew", getBool(p, "getIsNewArrival", false));
        String badge = bestSeller ? "Bán chạy" : (isNew ? "Mới" : (originalPrice != null ? "Ưu đãi" : null));

        int stock = getInt(p, "getStock", getInt(p, "getStockQuantity", 20));
        boolean inStock = stock > 0;

        String occasionSlug = "";
        String occasionName = "";
        try {
            Method m = p.getClass().getMethod("getCategory");
            Object catObj = m.invoke(p);
            if (catObj instanceof Category cat) {
                occasionSlug = getStr(cat, "getSlug", "");
                occasionName = getStr(cat, "getName", "");
            }
        } catch (Exception ignored) {
        }

        return DiscoveryProductDTO.builder()
                .id(id)
                .sku(sku)
                .name(name)
                .imageUrl(imageUrl)
                .price(finalPrice)
                .originalPrice(originalPrice)
                .discountPercent(discountPercent)
                .badge(badge)
                .deliveryEstimate(getStr(p, "getDeliveryEstimate", "Giao hỏa tốc 90p"))
                .occasionSlug(occasionSlug)
                .occasionName(occasionName)
                .style(getStr(p, "getStyle", "Bó hoa"))
                .flowerType(getStr(p, "getFlowerType", "Hoa hồng"))
                .colorTone(getStr(p, "getColorTone", "Hồng pastel"))
                .inStock(inStock)
                .stockQuantity(stock)
                .build();
    }

    // ==================== HÀM BẢO MẬT & LÀM SẠCH THAM SỐ ====================
    private String sanitizeKeyword(String input) {
        if (input == null) return "";
        String cleaned = input.trim()
                .replaceAll("[<>\"';\\\\`%$]", "")
                .replaceAll("\\s+", " ");
        return cleaned.length() > MAX_KEYWORD_LENGTH
                ? cleaned.substring(0, MAX_KEYWORD_LENGTH)
                : cleaned;
    }

    private String sanitizeFilter(String input) {
        if (input == null) return "";
        String cleaned = input.trim().replaceAll("[<>\"';\\\\`%$]", "");
        return cleaned.length() > MAX_FILTER_LENGTH
                ? cleaned.substring(0, MAX_FILTER_LENGTH)
                : cleaned;
    }

    private BigDecimal sanitizePrice(BigDecimal price) {
        if (price == null) return null;
        if (price.compareTo(BigDecimal.ZERO) < 0) return BigDecimal.ZERO;
        if (price.compareTo(MAX_ALLOWED_PRICE) > 0) return MAX_ALLOWED_PRICE;
        return price;
    }

    private String sanitizeSort(String sort) {
        if (sort == null) return "popular";
        return switch (sort.trim().toLowerCase(Locale.ROOT)) {
            case "price_asc", "price_desc", "newest", "popular" -> sort.trim().toLowerCase(Locale.ROOT);
            default -> "popular";
        };
    }

    private String normalizeText(String s) {
        if (s == null) return "";
        String temp = Normalizer.normalize(s, Normalizer.Form.NFD);
        return temp.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    // Reflection getters an toàn với mọi biến thể tên cột DB
    private String getStr(Object obj, String method, String fallback) {
        try {
            Object val = obj.getClass().getMethod(method).invoke(obj);
            return val != null && !val.toString().isBlank() ? val.toString() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private Long getLong(Object obj, String method) {
        try {
            Object val = obj.getClass().getMethod(method).invoke(obj);
            return val instanceof Number n ? n.longValue() : null;
        } catch (Exception e) {
            return null;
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