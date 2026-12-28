package flower_backend.controller;

import flower_backend.dto.AdminOrderDtos.*;
import flower_backend.service.AdminOrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/admin/live-orders")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
public class AdminOrderController {

    private final AdminOrderService adminOrderService;

    @GetMapping
    public ResponseEntity<List<OrderBoardItemDto>> getLiveOrders(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false, defaultValue = "ALL") String status,
            @RequestParam(required = false, defaultValue = "ALL") String paymentStatus,
            @RequestParam(required = false, defaultValue = "ALL") String deliveryType
    ) {
        return ResponseEntity.ok(
                adminOrderService.getLiveOrders(keyword, date, status, paymentStatus, deliveryType)
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderDetailDto> getOrderDetail(@PathVariable Long id) {
        return ResponseEntity.ok(adminOrderService.getOrderDetail(id));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<OrderBoardItemDto> updateOrderStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateOrderStatusRequest request
    ) {
        return ResponseEntity.ok(adminOrderService.transitionOrderStatus(id, request));
    }

    @PatchMapping("/{id}/confirm-deposit")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<OrderBoardItemDto> confirmDeposit(@PathVariable Long id) {
        return ResponseEntity.ok(adminOrderService.confirmOrderDeposit(id));
    }

    @PatchMapping("/{id}/confirm-payment")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<OrderBoardItemDto> confirmPayment(@PathVariable Long id) {
        return ResponseEntity.ok(adminOrderService.confirmOrderPayment(id));
    }

    @GetMapping("/sync-check")
    public ResponseEntity<OrderSyncCheckDto> checkServerSync() {
        return ResponseEntity.ok(adminOrderService.checkServerOrderSync());
    }
}