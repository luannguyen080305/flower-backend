package flower_backend.controller;

import flower_backend.dto.ShippingDtos.*;
import flower_backend.service.ShippingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/shipping")
@RequiredArgsConstructor
public class ShippingController {

    private final ShippingService shippingService;

    // --- Quản lý đội ngũ Shipper nội bộ ---

    @GetMapping("/shippers")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<ShipperDto>> getShippers() {
        return ResponseEntity.ok(shippingService.getAllShippers());
    }

    @PostMapping("/shippers")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ShipperDto> createShipper(@RequestBody SaveShipperRequest request) {
        return ResponseEntity.ok(shippingService.createShipper(request));
    }

    @PutMapping("/shippers/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ShipperDto> updateShipper(
            @PathVariable Long id,
            @RequestBody SaveShipperRequest request
    ) {
        return ResponseEntity.ok(shippingService.updateShipper(id, request));
    }

    // --- Điều phối chuyến giao & cập nhật trạng thái ---

    @GetMapping("/shipments")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<List<ShipmentItemDto>> getShipments(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(shippingService.getShipments(status, keyword));
    }

    @PutMapping("/shipments/{id}/assign")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ShipmentItemDto> assignShipment(
            @PathVariable Long id,
            @RequestBody AssignShipmentRequest request
    ) {
        return ResponseEntity.ok(shippingService.assignCarrierOrShipper(id, request));
    }

    @PostMapping("/shipments/{id}/dispatch-partner")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ShipmentItemDto> dispatchPartnerApi(
            @PathVariable Long id,
            @RequestParam(defaultValue = "AHAMOVE") String provider
    ) {
        return ResponseEntity.ok(shippingService.dispatchPartnerApi(id, provider));
    }

    @PutMapping("/shipments/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<ShipmentItemDto> updateStatus(
            @PathVariable Long id,
            @RequestBody UpdateDeliveryStatusRequest request
    ) {
        return ResponseEntity.ok(shippingService.updateDeliveryStatus(id, request));
    }

    // --- Webhook Callback từ Ahamove / GrabExpress (xác thực header secret) ---

    @PostMapping("/webhook/partner-callback")
    public ResponseEntity<ShipmentItemDto> partnerCallback(
            @RequestHeader(value = "X-Partner-Webhook-Secret", required = false) String secret,
            @RequestBody PartnerWebhookPayload payload
    ) {
        return ResponseEntity.ok(shippingService.handlePartnerCallback(secret, payload));
    }
}