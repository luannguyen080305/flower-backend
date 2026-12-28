package flower_backend.controller;

import flower_backend.dto.OrderTrackingDtos.*;
import flower_backend.service.OrderTrackingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class OrderTrackingController {

    private final OrderTrackingService trackingService;

    // ==================== 1. KHÁCH CÓ TÀI KHOẢN ====================

    @GetMapping("/api/account/orders")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<AccountOrderSummaryDto>> getMyOrders(
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(trackingService.getMyOrders(keyword));
    }

    @GetMapping("/api/account/orders/{orderId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OrderTrackingDto> getMyOrderDetail(@PathVariable Long orderId) {
        return ResponseEntity.ok(trackingService.getMyOrderDetail(orderId));
    }

    @PostMapping("/api/account/orders/{orderId}/approve-photo")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OrderTrackingDto> approvePhotoByAccount(
            @PathVariable Long orderId,
            @Valid @RequestBody(required = false) ApprovalDecisionRequest request
    ) {
        return ResponseEntity.ok(
                trackingService.approveByAccount(orderId, request != null ? request : new ApprovalDecisionRequest())
        );
    }

    @PostMapping("/api/account/orders/{orderId}/request-revision")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OrderTrackingDto> requestRevisionByAccount(
            @PathVariable Long orderId,
            @Valid @RequestBody RevisionRequest request
    ) {
        return ResponseEntity.ok(trackingService.requestRevisionByAccount(orderId, request));
    }

    // ==================== 2. KHÁCH KHÔNG CÓ TÀI KHOẢN ====================

    @GetMapping("/api/storefront/orders/lookup")
    public ResponseEntity<OrderTrackingDto> lookupGuestOrder(
            @RequestParam String orderCode,
            @RequestParam String phone
    ) {
        return ResponseEntity.ok(trackingService.lookupGuestOrder(orderCode, phone));
    }

    @PostMapping("/api/storefront/orders/approve-photo")
    public ResponseEntity<OrderTrackingDto> approvePhotoByGuest(
            @Valid @RequestBody GuestApproveRequest request
    ) {
        return ResponseEntity.ok(trackingService.approveByGuest(request));
    }

    @PostMapping("/api/storefront/orders/request-revision")
    public ResponseEntity<OrderTrackingDto> requestRevisionByGuest(
            @Valid @RequestBody GuestRevisionRequest request
    ) {
        return ResponseEntity.ok(trackingService.requestRevisionByGuest(request));
    }

    // ==================== 3. TRẢ ẢNH QUA SIGNED URL GIỚI HẠN THỜI GIAN ====================

    @GetMapping("/api/storefront/orders/media/{mediaId}")
    public ResponseEntity<byte[]> serveSignedMedia(
            @PathVariable Long mediaId,
            @RequestParam Long orderId,
            @RequestParam long exp,
            @RequestParam String sig
    ) {
        OrderTrackingService.ServedMedia served = trackingService.serveSignedMedia(mediaId, orderId, exp, sig);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(served.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + served.downloadName() + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store, max-age=0")
                .header("X-Content-Type-Options", "nosniff")
                .header("Referrer-Policy", "no-referrer")
                .body(served.bytes());
    }

    // ==================== 4. XƯỞNG / ADMIN TẢI ẢNH ====================

    @GetMapping("/api/admin/live-orders/{orderId}/media")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<AdminOrderMediaSummaryDto> getAdminOrderMedia(@PathVariable Long orderId) {
        return ResponseEntity.ok(trackingService.getAdminOrderMedia(orderId));
    }

    @PostMapping(value = "/api/admin/live-orders/{orderId}/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<AdminOrderMediaSummaryDto> uploadOrderMedia(
            @PathVariable Long orderId,
            @RequestParam("mediaType") String mediaType,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String note,
            @RequestParam(defaultValue = "true") boolean autoApproveAfter15m,
            @RequestParam(defaultValue = "false") boolean completeOnProof
    ) {
        return ResponseEntity.ok(
                trackingService.uploadOrderMedia(orderId, mediaType, file, note, autoApproveAfter15m, completeOnProof)
        );
    }
}