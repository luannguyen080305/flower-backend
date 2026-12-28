package flower_backend.controller;

import flower_backend.dto.ProductAdminDtos.*;
import flower_backend.entity.ProductAttribute;
import flower_backend.service.ImageCompressionService;
import flower_backend.service.ProductAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/product-management")
@RequiredArgsConstructor
public class ProductAdminController {

    private final ProductAdminService productAdminService;
    private final ImageCompressionService imageCompressionService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<List<ProductAdminDto>> listProducts(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok(productAdminService.getAllProducts(keyword, categoryId, status));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductAdminDto> createProduct(@RequestBody UpsertProductRequest request) {
        return ResponseEntity.ok(productAdminService.createProduct(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductAdminDto> updateProduct(
            @PathVariable Long id,
            @RequestBody UpsertProductRequest request
    ) {
        return ResponseEntity.ok(productAdminService.updateProduct(id, request));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductAdminDto> updateStatus(
            @PathVariable Long id,
            @RequestBody QuickStatusRequest request
    ) {
        return ResponseEntity.ok(productAdminService.updateAvailabilityStatus(id, request.getAvailabilityStatus()));
    }

    @PostMapping(value = "/upload-image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> uploadProductImage(@RequestPart("file") MultipartFile file) {
        String url = imageCompressionService.validateCompressAndSave(file, "PROD");
        return ResponseEntity.ok(Map.of("imageUrl", url));
    }

    // --- Danh mục & Thuộc tính ---

    @GetMapping("/categories")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<List<CategoryDto>> getCategories() {
        return ResponseEntity.ok(productAdminService.getCategories());
    }

    @PostMapping("/categories")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<CategoryDto> createCategory(@RequestBody CategoryDto request) {
        return ResponseEntity.ok(productAdminService.createCategory(request));
    }

    @GetMapping("/attributes")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<List<ProductAttribute>> getAttributes() {
        return ResponseEntity.ok(productAdminService.getAllAttributes());
    }

    @PostMapping("/attributes")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductAttribute> addAttribute(@RequestBody AttributeRequest request) {
        return ResponseEntity.ok(productAdminService.addAttribute(request));
    }

    @DeleteMapping("/attributes/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteAttribute(@PathVariable Long id) {
        productAdminService.deleteAttribute(id);
        return ResponseEntity.noContent().build();
    }
}