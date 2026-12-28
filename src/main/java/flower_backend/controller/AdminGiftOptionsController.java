package flower_backend.controller;

import flower_backend.entity.*;
import flower_backend.repository.*;
import lombok.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;

@RestController
@RequestMapping("/api/admin/gift-options")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminGiftOptionsController {

    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final ProductAddonRepository addonRepository;
    private final GreetingTemplateRepository greetingRepository;

    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024; // 5MB
    private static final Set<String> ALLOWED_EXT = Set.of(".jpg", ".jpeg", ".png", ".webp");

    // ==================== 0. UPLOAD ẢNH TỪ MÁY TÍNH ====================

    @PostMapping(value = "/upload-image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadImageResponse> uploadImage(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn tệp ảnh hợp lệ.");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dung lượng ảnh tối đa là 5MB.");
        }

        String contentType = file.getContentType();
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ chấp nhận tệp hình ảnh (JPG, PNG, WEBP).");
        }

        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "image.jpg";
        int dotIdx = originalName.lastIndexOf('.');
        String ext = dotIdx >= 0 ? originalName.substring(dotIdx).toLowerCase(Locale.ROOT) : ".jpg";
        if (!ALLOWED_EXT.contains(ext)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Định dạng ảnh hỗ trợ: .jpg, .jpeg, .png, .webp");
        }

        try {
            Path uploadDir = Paths.get("uploads", "gift-options").toAbsolutePath().normalize();
            Files.createDirectories(uploadDir);

            String savedFilename = UUID.randomUUID() + ext;
            Path targetPath = uploadDir.resolve(savedFilename).normalize();
            Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);

            String publicUrl = ServletUriComponentsBuilder.fromCurrentContextPath()
                    .path("/api/storefront/products/images/")
                    .path(savedFilename)
                    .toUriString();

            return ResponseEntity.ok(new UploadImageResponse(publicUrl));
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể lưu tệp ảnh lên máy chủ.");
        }
    }

    // ==================== 1. QUẢN LÝ KÍCH THƯỚC THEO SẢN PHẨM ====================

    @GetMapping("/products/{productId}/variants")
    public ResponseEntity<List<VariantAdminDTO>> getProductVariants(@PathVariable Long productId) {
        List<VariantAdminDTO> list = variantRepository.findAll().stream()
                .filter(v -> v.getProduct() != null && Objects.equals(v.getProduct().getId(), productId))
                .sorted(Comparator.comparingInt(v -> v.getSortOrder() != null ? v.getSortOrder() : 0))
                .map(this::toVariantDTO)
                .toList();
        return ResponseEntity.ok(list);
    }

    @PostMapping("/products/{productId}/variants")
    public ResponseEntity<VariantAdminDTO> createVariant(
            @PathVariable Long productId,
            @RequestBody VariantUpsertRequest req
    ) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm."));

        validateVariantReq(req);

        ProductVariant variant = ProductVariant.builder()
                .product(product)
                .variantName(req.getVariantName().trim())
                .skuSuffix(req.getSkuSuffix() != null ? req.getSkuSuffix().trim().toUpperCase() : "STD")
                .description(req.getDescription() != null ? req.getDescription().trim() : "")
                .price(req.getPrice())
                .salePrice(req.getSalePrice())
                .imageUrl(req.getImageUrl() != null ? req.getImageUrl().trim() : "")
                .stock(req.getStock() != null ? Math.max(0, req.getStock()) : 10)
                .sortOrder(req.getSortOrder() != null ? req.getSortOrder() : 1)
                .isActive(req.getIsActive() == null || req.getIsActive())
                .build();

        return ResponseEntity.ok(toVariantDTO(variantRepository.save(variant)));
    }

    @PutMapping("/variants/{variantId}")
    public ResponseEntity<VariantAdminDTO> updateVariant(
            @PathVariable Long variantId,
            @RequestBody VariantUpsertRequest req
    ) {
        ProductVariant variant = variantRepository.findById(variantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy kích thước."));

        validateVariantReq(req);

        variant.setVariantName(req.getVariantName().trim());
        variant.setSkuSuffix(req.getSkuSuffix() != null ? req.getSkuSuffix().trim().toUpperCase() : variant.getSkuSuffix());
        variant.setDescription(req.getDescription() != null ? req.getDescription().trim() : "");
        variant.setPrice(req.getPrice());
        variant.setSalePrice(req.getSalePrice());
        variant.setImageUrl(req.getImageUrl() != null ? req.getImageUrl().trim() : "");
        if (req.getStock() != null) variant.setStock(Math.max(0, req.getStock()));
        if (req.getSortOrder() != null) variant.setSortOrder(req.getSortOrder());
        if (req.getIsActive() != null) variant.setIsActive(req.getIsActive());

        return ResponseEntity.ok(toVariantDTO(variantRepository.save(variant)));
    }

    @DeleteMapping("/variants/{variantId}")
    public ResponseEntity<Void> deleteVariant(@PathVariable Long variantId) {
        if (!variantRepository.existsById(variantId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy kích thước.");
        }
        variantRepository.deleteById(variantId);
        return ResponseEntity.noContent().build();
    }

    // ==================== 2. QUẢN LÝ QUÀ TẶNG MUA KÈM (ADD-ONS) ====================

    @GetMapping("/addons")
    public ResponseEntity<List<ProductAddon>> getAllAddons() {
        return ResponseEntity.ok(addonRepository.findAll());
    }

    @PostMapping("/addons")
    public ResponseEntity<ProductAddon> createAddon(@RequestBody ProductAddon req) {
        validateAddonReq(req);
        ProductAddon addon = ProductAddon.builder()
                .code(req.getCode().trim().toUpperCase())
                .name(req.getName().trim())
                .categoryType(req.getCategoryType() != null ? req.getCategoryType().trim().toUpperCase() : "GIFT")
                .price(req.getPrice())
                .imageUrl(req.getImageUrl() != null ? req.getImageUrl().trim() : "")
                .description(req.getDescription() != null ? req.getDescription().trim() : "")
                .stock(req.getStock() != null ? Math.max(0, req.getStock()) : 50)
                .isActive(req.getIsActive() == null || req.getIsActive())
                .build();
        return ResponseEntity.ok(addonRepository.save(addon));
    }

    @PutMapping("/addons/{id}")
    public ResponseEntity<ProductAddon> updateAddon(@PathVariable Long id, @RequestBody ProductAddon req) {
        ProductAddon addon = addonRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy quà kèm."));
        validateAddonReq(req);
        addon.setCode(req.getCode().trim().toUpperCase());
        addon.setName(req.getName().trim());
        addon.setCategoryType(req.getCategoryType() != null ? req.getCategoryType().trim().toUpperCase() : addon.getCategoryType());
        addon.setPrice(req.getPrice());
        addon.setImageUrl(req.getImageUrl() != null ? req.getImageUrl().trim() : "");
        addon.setDescription(req.getDescription() != null ? req.getDescription().trim() : "");
        if (req.getStock() != null) addon.setStock(Math.max(0, req.getStock()));
        if (req.getIsActive() != null) addon.setIsActive(req.getIsActive());
        return ResponseEntity.ok(addonRepository.save(addon));
    }

    @DeleteMapping("/addons/{id}")
    public ResponseEntity<Void> deleteAddon(@PathVariable Long id) {
        addonRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }

    // ==================== 3. QUẢN LÝ THƯ VIỆN LỜI CHÚC ====================

    @GetMapping("/greetings")
    public ResponseEntity<List<GreetingTemplate>> getAllGreetings() {
        return ResponseEntity.ok(greetingRepository.findAll());
    }

    @PostMapping("/greetings")
    public ResponseEntity<GreetingTemplate> createGreeting(@RequestBody GreetingTemplate req) {
        if (req.getTitle() == null || req.getTitle().isBlank() || req.getContent() == null || req.getContent().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập tiêu đề và nội dung lời chúc.");
        }
        GreetingTemplate tpl = GreetingTemplate.builder()
                .occasion(req.getOccasion() != null && !req.getOccasion().isBlank() ? req.getOccasion().trim() : "Sinh nhật")
                .title(req.getTitle().trim())
                .content(req.getContent().trim())
                .isActive(req.getIsActive() == null || req.getIsActive())
                .build();
        return ResponseEntity.ok(greetingRepository.save(tpl));
    }

    @PutMapping("/greetings/{id}")
    public ResponseEntity<GreetingTemplate> updateGreeting(@PathVariable Long id, @RequestBody GreetingTemplate req) {
        GreetingTemplate tpl = greetingRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mẫu lời chúc."));
        if (req.getOccasion() != null && !req.getOccasion().isBlank()) tpl.setOccasion(req.getOccasion().trim());
        if (req.getTitle() != null && !req.getTitle().isBlank()) tpl.setTitle(req.getTitle().trim());
        if (req.getContent() != null && !req.getContent().isBlank()) tpl.setContent(req.getContent().trim());
        if (req.getIsActive() != null) tpl.setIsActive(req.getIsActive());
        return ResponseEntity.ok(greetingRepository.save(tpl));
    }

    @DeleteMapping("/greetings/{id}")
    public ResponseEntity<Void> deleteGreeting(@PathVariable Long id) {
        greetingRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }

    // ==================== HELPER & DTO NỘI BỘ ====================

    private void validateVariantReq(VariantUpsertRequest req) {
        if (req.getVariantName() == null || req.getVariantName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên kích thước không được để trống.");
        }
        if (req.getPrice() == null || req.getPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá kích thước không hợp lệ.");
        }
    }

    private void validateAddonReq(ProductAddon req) {
        if (req.getCode() == null || req.getCode().isBlank() || req.getName() == null || req.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập mã và tên quà tặng mua kèm.");
        }
        if (req.getPrice() == null || req.getPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá sản phẩm mua kèm không hợp lệ.");
        }
    }

    private VariantAdminDTO toVariantDTO(ProductVariant v) {
        return VariantAdminDTO.builder()
                .id(v.getId())
                .productId(v.getProduct() != null ? v.getProduct().getId() : null)
                .variantName(v.getVariantName())
                .skuSuffix(v.getSkuSuffix())
                .description(v.getDescription())
                .price(v.getPrice())
                .salePrice(v.getSalePrice())
                .imageUrl(v.getImageUrl())
                .stock(v.getStock())
                .sortOrder(v.getSortOrder())
                .isActive(v.getIsActive())
                .build();
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class UploadImageResponse {
        private String imageUrl;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class VariantAdminDTO {
        private Long id;
        private Long productId;
        private String variantName;
        private String skuSuffix;
        private String description;
        private BigDecimal price;
        private BigDecimal salePrice;
        private String imageUrl;
        private Integer stock;
        private Integer sortOrder;
        private Boolean isActive;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class VariantUpsertRequest {
        private String variantName;
        private String skuSuffix;
        private String description;
        private BigDecimal price;
        private BigDecimal salePrice;
        private String imageUrl;
        private Integer stock;
        private Integer sortOrder;
        private Boolean isActive;
    }
}