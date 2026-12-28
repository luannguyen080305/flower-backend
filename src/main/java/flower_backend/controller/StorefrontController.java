package flower_backend.controller;

import flower_backend.entity.*;
import flower_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
public class StorefrontController {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final WishTemplateRepository wishTemplateRepository;
    private final VoucherRepository voucherRepository;

    @GetMapping("/products")
    public List<Product> getProducts(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword) {
        if ((category == null || category.isBlank()) && (keyword == null || keyword.isBlank())) {
            return productRepository.findByIsActiveTrueOrderByCreatedAtDesc();
        }
        return productRepository.searchProducts(
                (category != null && !category.isBlank()) ? category : null,
                (keyword != null && !keyword.isBlank()) ? keyword : null
        );
    }

    @GetMapping("/products/{slug}")
    public ResponseEntity<Product> getProductDetail(@PathVariable String slug) {
        return productRepository.findBySlug(slug)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/categories")
    public List<Category> getCategories(@RequestParam(required = false) Category.CategoryType type) {
        if (type != null) {
            return categoryRepository.findByType(type);
        }
        return categoryRepository.findAll();
    }

    @GetMapping("/wishes")
    public List<WishTemplate> getWishes(@RequestParam(required = false) String occasion) {
        if (occasion != null && !occasion.isBlank()) {
            return wishTemplateRepository.findByOccasionNameContainingIgnoreCase(occasion);
        }
        return wishTemplateRepository.findAll();
    }

    @GetMapping("/vouchers/check")
    public ResponseEntity<?> checkVoucher(@RequestParam String code) {
        if (code == null || code.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        LocalDateTime now = LocalDateTime.now();
        return voucherRepository.findByCodeAndIsActiveTrue(code.trim().toUpperCase())
                .filter(v -> v.getStartsAt() == null || !now.isBefore(v.getStartsAt()))
                .filter(v -> v.getExpiredAt() == null || v.getExpiredAt().isAfter(now))
                .filter(v -> v.getUsageLimit() == null || v.getUsedCount() < v.getUsageLimit())
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.badRequest().build());
    }
}