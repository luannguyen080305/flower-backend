package flower_backend.controller;

import flower_backend.dto.productdetail.*;
import flower_backend.service.ProductDetailService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.net.MalformedURLException;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/storefront/products")
@RequiredArgsConstructor
public class ProductDetailController {

    private final ProductDetailService productDetailService;

    @GetMapping("/{id}")
    public ResponseEntity<ProductDetailResponse> getProductDetail(@PathVariable("id") Long id) {
        return ResponseEntity.ok(productDetailService.getProductDetail(id));
    }

    @PostMapping("/customize-validate")
    public ResponseEntity<CustomizedCartItemResponse> validateAndCalculate(
            @RequestBody CustomizeCartRequest request
    ) {
        return ResponseEntity.ok(productDetailService.validateAndCalculateCustomization(request));
    }

    @GetMapping("/images/{filename:.+}")
    public ResponseEntity<Resource> serveGiftOptionImage(@PathVariable("filename") String filename) {
        if (filename == null || !filename.matches("^[a-zA-Z0-9._-]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên tệp không hợp lệ.");
        }

        try {
            Path uploadDir = Paths.get("uploads", "gift-options").toAbsolutePath().normalize();
            Path filePath = uploadDir.resolve(filename).normalize();
            if (!filePath.startsWith(uploadDir) || !Files.exists(filePath)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hình ảnh.");
            }

            Resource resource = new UrlResource(filePath.toUri());
            String lower = filename.toLowerCase();
            MediaType mediaType = MediaType.IMAGE_JPEG;
            if (lower.endsWith(".png")) mediaType = MediaType.IMAGE_PNG;
            else if (lower.endsWith(".webp")) mediaType = MediaType.parseMediaType("image/webp");

            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .cacheControl(CacheControl.maxAge(7, TimeUnit.DAYS))
                    .body(resource);
        } catch (MalformedURLException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hình ảnh.");
        }
    }
}