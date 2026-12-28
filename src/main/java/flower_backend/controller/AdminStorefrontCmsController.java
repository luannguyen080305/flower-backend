package flower_backend.controller;

import flower_backend.entity.StorefrontBanner;
import flower_backend.entity.StorefrontBanner.ApprovalStatus;
import flower_backend.entity.StorefrontSetting;
import flower_backend.entity.StorefrontStorySection;
import flower_backend.service.ImageUploadOptimizationService;
import flower_backend.service.StorefrontService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/storefront")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminStorefrontCmsController {

    private final StorefrontService storefrontService;
    private final ImageUploadOptimizationService imageOptimizationService;

    // Upload ảnh có kiểm tra định dạng & nén tối ưu dung lượng
    @PostMapping("/upload-image")
    public ResponseEntity<Object> uploadCmsImage(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "folder", defaultValue = "storefront") String folder
    ) {
        String optimizedUrl = imageOptimizationService.storeAndOptimizeImage(file, folder);
        return ResponseEntity.ok(Map.of("url", optimizedUrl));
    }

    // Banner Hero
    @GetMapping("/banners")
    public ResponseEntity<List<StorefrontBanner>> getBanners() {
        return ResponseEntity.ok(storefrontService.getAllBannersForAdmin());
    }

    @PostMapping("/banners")
    public ResponseEntity<StorefrontBanner> saveBanner(@RequestBody StorefrontBanner request) {
        return ResponseEntity.ok(storefrontService.saveBanner(request));
    }

    @PatchMapping("/banners/{id}/approval")
    public ResponseEntity<StorefrontBanner> approveBanner(
            @PathVariable Long id,
            @RequestParam ApprovalStatus status
    ) {
        return ResponseEntity.ok(storefrontService.approveBanner(id, status));
    }

    @DeleteMapping("/banners/{id}")
    public ResponseEntity<Object> deleteBanner(@PathVariable Long id) {
        storefrontService.deleteBanner(id);
        return ResponseEntity.ok(Map.of("message", "Đã xóa banner."));
    }

    // Câu chuyện thương hiệu (Our Story)
    @GetMapping("/stories")
    public ResponseEntity<List<StorefrontStorySection>> getStories() {
        return ResponseEntity.ok(storefrontService.getAllStoriesForAdmin());
    }

    @PostMapping("/stories")
    public ResponseEntity<StorefrontStorySection> saveStory(@RequestBody StorefrontStorySection request) {
        return ResponseEntity.ok(storefrontService.saveStorySection(request));
    }

    @PatchMapping("/stories/{id}/approval")
    public ResponseEntity<StorefrontStorySection> approveStory(
            @PathVariable Long id,
            @RequestParam ApprovalStatus status
    ) {
        return ResponseEntity.ok(storefrontService.approveStorySection(id, status));
    }

    @DeleteMapping("/stories/{id}")
    public ResponseEntity<Object> deleteStory(@PathVariable Long id) {
        storefrontService.deleteStorySection(id);
        return ResponseEntity.ok(Map.of("message", "Đã xóa mục câu chuyện."));
    }

    // Thông tin cửa hàng & Slogan
    @PutMapping("/settings")
    public ResponseEntity<StorefrontSetting> updateSettings(@RequestBody StorefrontSetting request) {
        return ResponseEntity.ok(storefrontService.updateStoreSettings(request));
    }
}