package flower_backend.controller;

import flower_backend.dto.PromotionDtos.*;
import flower_backend.service.PromotionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PromotionController {

    private final PromotionService promotionService;

    // ==================== ADMIN ENDPOINTS ====================

    @GetMapping("/api/admin/promotions/vouchers")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<VoucherDto>> getVouchers(@RequestParam(required = false) String keyword) {
        return ResponseEntity.ok(promotionService.getAllVouchers(keyword));
    }

    @PostMapping("/api/admin/promotions/vouchers")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<VoucherDto> createVoucher(@RequestBody SaveVoucherRequest request) {
        return ResponseEntity.ok(promotionService.createVoucher(request));
    }

    @PutMapping("/api/admin/promotions/vouchers/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<VoucherDto> updateVoucher(
            @PathVariable Long id,
            @RequestBody SaveVoucherRequest request
    ) {
        return ResponseEntity.ok(promotionService.updateVoucher(id, request));
    }

    @PatchMapping("/api/admin/promotions/vouchers/{id}/toggle")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<VoucherDto> toggleVoucher(@PathVariable Long id) {
        return ResponseEntity.ok(promotionService.toggleVoucher(id));
    }

    @GetMapping("/api/admin/promotions/vouchers/usage-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<VoucherUsageLogDto>> getUsageLogs(
            @RequestParam(required = false) Long voucherId
    ) {
        return ResponseEntity.ok(promotionService.getVoucherUsageLogs(voucherId));
    }

    @GetMapping("/api/admin/promotions/flash-sales")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<FlashSaleDto>> getFlashSales() {
        return ResponseEntity.ok(promotionService.getAllFlashSales());
    }

    @PostMapping("/api/admin/promotions/flash-sales")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FlashSaleDto> createFlashSale(@RequestBody SaveFlashSaleRequest request) {
        return ResponseEntity.ok(promotionService.createFlashSale(request));
    }

    @PutMapping("/api/admin/promotions/flash-sales/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FlashSaleDto> updateFlashSale(
            @PathVariable Long id,
            @RequestBody SaveFlashSaleRequest request
    ) {
        return ResponseEntity.ok(promotionService.updateFlashSale(id, request));
    }

    @PatchMapping("/api/admin/promotions/flash-sales/{id}/toggle")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FlashSaleDto> toggleFlashSale(@PathVariable Long id) {
        return ResponseEntity.ok(promotionService.toggleFlashSale(id));
    }

    @GetMapping("/api/admin/promotions/flash-sales/targets")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<TargetOptionDto>> getFlashSaleTargets() {
        return ResponseEntity.ok(promotionService.getAvailableFlashSaleTargets());
    }

    // ==================== PUBLIC CHECKOUT ENDPOINT (BACKEND TÍNH GIẢM GIÁ) ====================

    @PostMapping("/api/public/promotions/preview-discount")
    public ResponseEntity<DiscountPreviewResponse> previewDiscount(@RequestBody DiscountPreviewRequest req) {
        return ResponseEntity.ok(
                promotionService.previewAndValidateVoucher(req.getVoucherCode(), req.getOrderSubtotal())
        );
    }
}