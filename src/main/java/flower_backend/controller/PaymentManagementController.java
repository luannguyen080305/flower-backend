package flower_backend.controller;

import flower_backend.dto.PaymentDtos.*;
import flower_backend.service.PaymentManagementService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PaymentManagementController {

    private final PaymentManagementService paymentService;

    // ==================== ADMIN ENDPOINTS (GIỚI HẠN QUYỀN XEM DỮ LIỆU THANH TOÁN) ====================

    @GetMapping("/api/admin/payments")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<PaymentTransactionDto>> getTransactions(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String reconciliation
    ) {
        return ResponseEntity.ok(paymentService.getTransactions(keyword, status, reconciliation));
    }

    @GetMapping("/api/admin/payments/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PaymentDetailDto> getTransactionDetail(@PathVariable Long id) {
        return ResponseEntity.ok(paymentService.getTransactionDetail(id));
    }

    @GetMapping("/api/admin/payments/webhook-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<WebhookLogDto>> getWebhookLogs() {
        return ResponseEntity.ok(paymentService.getRecentWebhookLogs());
    }

    @PostMapping("/api/admin/payments/{id}/adjust")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PaymentTransactionDto> adjustTransaction(
            @PathVariable Long id,
            @RequestBody ControlledAdjustmentRequest request
    ) {
        return ResponseEntity.ok(paymentService.executeControlledAdjustment(id, request));
    }

    @GetMapping("/api/admin/payments/export-csv")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String reconciliation
    ) {
        byte[] csvBytes = paymentService.exportReconciliationCsv(status, reconciliation);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=doi-soat-thanh-toan.csv")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csvBytes);
    }

    // ==================== PUBLIC WEBHOOK ENDPOINT CHO SEPAY / PAYOS ====================

    @PostMapping("/api/public/payments/webhook/sepay-payos")
    public ResponseEntity<PaymentTransactionDto> receiveGatewayWebhook(
            @RequestHeader(value = "X-Webhook-Signature", required = false) String signature,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody GatewayWebhookRequest payload
    ) {
        return ResponseEntity.ok(paymentService.processGatewayWebhook(signature, authorization, payload));
    }
}