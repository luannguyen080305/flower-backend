package flower_backend.service;

import flower_backend.dto.ProductAdminDtos.*;
import flower_backend.entity.*;
import flower_backend.entity.Product.ProductAvailabilityStatus;
import flower_backend.entity.ProductAttribute.AttributeType;
import flower_backend.repository.CategoryRepository;
import flower_backend.repository.ProductAttributeRepository;
import flower_backend.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductAdminService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductAttributeRepository attributeRepository;

    public List<ProductAdminDto> getAllProducts(String keyword, Long categoryId, String status) {
        String kw = keyword != null ? keyword.trim().toLowerCase() : "";

        return productRepository.findAll().stream()
                .filter(p -> kw.isEmpty()
                        || (p.getName() != null && p.getName().toLowerCase().contains(kw))
                        || (p.getSku() != null && p.getSku().toLowerCase().contains(kw))
                        || (p.getFlowerType() != null && p.getFlowerType().toLowerCase().contains(kw)))
                .filter(p -> categoryId == null
                        || (p.getCategory() != null && Objects.equals(p.getCategory().getId(), categoryId)))
                .filter(p -> status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)
                        || (p.getAvailabilityStatus() != null && status.equalsIgnoreCase(p.getAvailabilityStatus().name())))
                .sorted(Comparator.comparing(Product::getId).reversed())
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public ProductAdminDto createProduct(UpsertProductRequest req) {
        validateBasicFields(req);

        String cleanSku = req.getSku().trim().toUpperCase();
        boolean skuExists = productRepository.findAll().stream()
                .anyMatch(p -> p.getSku() != null && p.getSku().equalsIgnoreCase(cleanSku));
        if (skuExists) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã SKU '" + cleanSku + "' đã tồn tại trên hệ thống.");
        }

        String finalSlug = resolveUniqueSlug(req.getSlug(), req.getName(), null);

        Product product = new Product();
        applyRequestToProduct(product, req, cleanSku, finalSlug);
        Product saved = productRepository.save(product);
        return toDto(saved);
    }

    @Transactional
    public ProductAdminDto updateProduct(Long id, UpsertProductRequest req) {
        validateBasicFields(req);
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm #" + id));

        String cleanSku = req.getSku().trim().toUpperCase();
        boolean skuDuplicate = productRepository.findAll().stream()
                .anyMatch(p -> !Objects.equals(p.getId(), id)
                        && p.getSku() != null && p.getSku().equalsIgnoreCase(cleanSku));
        if (skuDuplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã SKU '" + cleanSku + "' đang thuộc về sản phẩm khác.");
        }

        String finalSlug = resolveUniqueSlug(req.getSlug(), req.getName(), id);

        applyRequestToProduct(product, req, cleanSku, finalSlug);
        Product saved = productRepository.save(product);
        return toDto(saved);
    }

    @Transactional
    public ProductAdminDto updateAvailabilityStatus(Long id, String statusStr) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm #" + id));

        ProductAvailabilityStatus status = parseStatus(statusStr);
        syncStatusFields(product, status);
        return toDto(productRepository.save(product));
    }

    // ==================== DANH MỤC & THUỘC TÍNH ====================

    public List<CategoryDto> getCategories() {
        return categoryRepository.findAllByOrderByDisplayOrderAscIdAsc().stream()
                .map(c -> CategoryDto.builder()
                        .id(c.getId())
                        .name(c.getName())
                        .slug(c.getSlug())
                        .description(c.getDescription())
                        .displayOrder(c.getDisplayOrder())
                        .isActive(c.getIsActive())
                        .build())
                .toList();
    }

    @Transactional
    public CategoryDto createCategory(CategoryDto req) {
        if (req.getName() == null || req.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên danh mục không được để trống.");
        }
        String baseSlug = slugify(req.getSlug() != null && !req.getSlug().isBlank() ? req.getSlug() : req.getName());
        String uniqueSlug = baseSlug;
        int counter = 1;
        while (categoryRepository.existsBySlug(uniqueSlug)) {
            uniqueSlug = baseSlug + "-" + counter++;
        }

        Category cat = categoryRepository.save(Category.builder()
                .name(req.getName().trim())
                .slug(uniqueSlug)
                .description(req.getDescription())
                .displayOrder(req.getDisplayOrder() != null ? req.getDisplayOrder() : 0)
                .isActive(true)
                .build());

        return CategoryDto.builder()
                .id(cat.getId()).name(cat.getName()).slug(cat.getSlug())
                .description(cat.getDescription()).displayOrder(cat.getDisplayOrder()).isActive(cat.getIsActive())
                .build();
    }

    public List<ProductAttribute> getAllAttributes() {
        return attributeRepository.findAllByOrderByAttrTypeAscAttrValueAsc();
    }

    @Transactional
    public ProductAttribute addAttribute(AttributeRequest req) {
        if (req.getAttrValue() == null || req.getAttrValue().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá trị thuộc tính không được để trống.");
        }
        AttributeType type = AttributeType.valueOf(req.getAttrType().toUpperCase());
        String val = req.getAttrValue().trim();
        if (attributeRepository.existsByAttrTypeAndAttrValueIgnoreCase(type, val)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Thuộc tính '" + val + "' đã tồn tại.");
        }
        return attributeRepository.save(ProductAttribute.builder()
                .attrType(type)
                .attrValue(val)
                .build());
    }

    @Transactional
    public void deleteAttribute(Long id) {
        attributeRepository.deleteById(id);
    }

    // ==================== HELPERS ====================

    private void validateBasicFields(UpsertProductRequest req) {
        if (req.getName() == null || req.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên mẫu hoa không được để trống.");
        }
        if (req.getSku() == null || req.getSku().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã SKU không được để trống.");
        }
        if (req.getPrice() == null || req.getPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá bán sản phẩm không hợp lệ.");
        }
        if (req.getSalePrice() != null && req.getSalePrice().compareTo(req.getPrice()) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá khuyến mãi không được lớn hơn giá niêm yết.");
        }
    }

    private void applyRequestToProduct(Product product, UpsertProductRequest req, String sku, String slug) {
        product.setSku(sku);
        product.setName(req.getName().trim());
        product.setSlug(slug);
        product.setPrice(req.getPrice());
        product.setSalePrice(req.getSalePrice());
        product.setStock(req.getStock() != null ? req.getStock() : 20);
        product.setDescription(req.getDescription());
        product.setOccasion(req.getOccasion());
        product.setStyle(req.getStyle());
        product.setFlowerType(req.getFlowerType());
        product.setColorTone(req.getColorTone());
        product.setPrepTimeMinutes(req.getPrepTimeMinutes() != null ? req.getPrepTimeMinutes() : 45);
        product.setDailyCapacity(req.getDailyCapacity() != null ? req.getDailyCapacity() : 20);

        if (req.getCategoryId() != null) {
            Category cat = categoryRepository.findById(req.getCategoryId()).orElse(null);
            product.setCategory(cat);
        } else {
            product.setCategory(null);
        }

        ProductAvailabilityStatus status = parseStatus(req.getAvailabilityStatus());
        syncStatusFields(product, status);

        // Cập nhật Album ảnh & thứ tự sắp xếp
        product.getImages().clear();
        if (req.getImages() != null && !req.getImages().isEmpty()) {
            for (int i = 0; i < req.getImages().size(); i++) {
                ProductImageDto imgDto = req.getImages().get(i);
                boolean isPrimary = (i == 0);
                product.getImages().add(ProductImage.builder()
                        .product(product)
                        .imageUrl(imgDto.getImageUrl())
                        .sortOrder(i)
                        .isPrimary(isPrimary)
                        .build());
            }
            product.setThumbnailUrl(req.getImages().get(0).getImageUrl());
        }

        // Cập nhật các phiên bản kích thước & giá tương ứng
        product.getVariants().clear();
        if (req.getVariants() != null) {
            for (int i = 0; i < req.getVariants().size(); i++) {
                ProductVariantDto vDto = req.getVariants().get(i);
                if (vDto.getVariantName() == null || vDto.getVariantName().isBlank()) continue;
                product.getVariants().add(ProductVariant.builder()
                        .product(product)
                        .variantName(vDto.getVariantName().trim())
                        .skuSuffix(vDto.getSkuSuffix())
                        .price(vDto.getPrice() != null ? vDto.getPrice() : req.getPrice())
                        .salePrice(vDto.getSalePrice())
                        .stock(vDto.getStock() != null ? vDto.getStock() : 10)
                        .sortOrder(i)
                        .build());
            }
        }
    }

    private void syncStatusFields(Product product, ProductAvailabilityStatus status) {
        product.setAvailabilityStatus(status);
        switch (status) {
            case FAST_90M -> {
                product.setDeliverySla(Product.DeliverySla.FAST_90M);
                product.setIsActive(true);
            }
            case PRE_ORDER_3H -> {
                product.setDeliverySla(Product.DeliverySla.PRE_ORDER_3H);
                product.setIsActive(true);
            }
            case OUT_OF_MATERIAL -> {
                product.setIsActive(true);
            }
            case HIDDEN, DISCONTINUED -> {
                product.setIsActive(false);
            }
        }
    }

    private ProductAvailabilityStatus parseStatus(String raw) {
        if (raw == null || raw.isBlank()) return ProductAvailabilityStatus.FAST_90M;
        try {
            return ProductAvailabilityStatus.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return ProductAvailabilityStatus.FAST_90M;
        }
    }

    private String resolveUniqueSlug(String customSlug, String name, Long excludeId) {
        String base = slugify(customSlug != null && !customSlug.isBlank() ? customSlug : name);
        String candidate = base;
        int idx = 1;
        while (isSlugTaken(candidate, excludeId)) {
            candidate = base + "-" + idx++;
        }
        return candidate;
    }

    private boolean isSlugTaken(String slug, Long excludeId) {
        return productRepository.findAll().stream()
                .anyMatch(p -> !Objects.equals(p.getId(), excludeId)
                        && p.getSlug() != null && p.getSlug().equalsIgnoreCase(slug));
    }

    public static String slugify(String input) {
        if (input == null) return "san-pham-hoa";
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD);
        Pattern pattern = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
        String noAccent = pattern.matcher(normalized).replaceAll("")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        return noAccent.isEmpty() ? "san-pham-hoa" : noAccent;
    }

    private ProductAdminDto toDto(Product p) {
        List<ProductImageDto> imgDtos = new ArrayList<>();
        if (p.getImages() != null && !p.getImages().isEmpty()) {
            imgDtos = p.getImages().stream()
                    .map(im -> ProductImageDto.builder()
                            .id(im.getId())
                            .imageUrl(im.getImageUrl())
                            .sortOrder(im.getSortOrder())
                            .isPrimary(im.getIsPrimary())
                            .build())
                    .toList();
        } else if (p.getThumbnailUrl() != null && !p.getThumbnailUrl().isBlank()) {
            imgDtos.add(ProductImageDto.builder()
                    .imageUrl(p.getThumbnailUrl())
                    .sortOrder(0)
                    .isPrimary(true)
                    .build());
        }

        List<ProductVariantDto> varDtos = p.getVariants() == null ? List.of() : p.getVariants().stream()
                .map(v -> ProductVariantDto.builder()
                        .id(v.getId())
                        .variantName(v.getVariantName())
                        .skuSuffix(v.getSkuSuffix())
                        .price(v.getPrice())
                        .salePrice(v.getSalePrice())
                        .stock(v.getStock())
                        .sortOrder(v.getSortOrder())
                        .build())
                .toList();

        return ProductAdminDto.builder()
                .id(p.getId())
                .sku(p.getSku())
                .name(p.getName())
                .slug(p.getSlug())
                .categoryId(p.getCategory() != null ? p.getCategory().getId() : null)
                .categoryName(p.getCategory() != null ? p.getCategory().getName() : "Chưa phân loại")
                .price(p.getPrice())
                .salePrice(p.getSalePrice())
                .stock(p.getStock())
                .description(p.getDescription())
                .thumbnailUrl(p.getThumbnailUrl())
                .occasion(p.getOccasion())
                .style(p.getStyle())
                .flowerType(p.getFlowerType())
                .colorTone(p.getColorTone())
                .availabilityStatus(p.getAvailabilityStatus() != null ? p.getAvailabilityStatus().name() : "FAST_90M")
                .prepTimeMinutes(p.getPrepTimeMinutes())
                .dailyCapacity(p.getDailyCapacity())
                .isActive(p.getIsActive())
                .images(imgDtos)
                .variants(varDtos)
                .build();
    }
}