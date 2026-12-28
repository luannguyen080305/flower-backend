package flower_backend.controller;

import flower_backend.dto.OrderPrintDto;
import flower_backend.service.OrderPrintService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/print-orders")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'FLORIST', 'SHIPPER')")
public class OrderPrintController {

    private final OrderPrintService printService;

    @GetMapping("/{orderId}")
    public ResponseEntity<OrderPrintDto> getPrintData(@PathVariable Long orderId) {
        return ResponseEntity.ok(printService.getPrintableOrderData(orderId));
    }

    @PostMapping("/{orderId}/log")
    public ResponseEntity<Void> logPrintEvent(
            @PathVariable Long orderId,
            @RequestBody Map<String, String> payload
    ) {
        String mode = payload.getOrDefault("mode", "SLIP_ONLY");
        printService.recordPrintAction(orderId, mode);
        return ResponseEntity.ok().build();
    }
}