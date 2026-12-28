package flower_backend.service;

import flower_backend.dto.PaymentDtos.*;
import flower_backend.entity.*;
import flower_backend.entity.PaymentAdjustmentLog.AdjustmentAction;
import flower_backend.entity.PaymentTransaction.PaymentGateway;
import flower_backend.entity.PaymentTransaction.ReconciliationStatus;
import flower_backend.entity.PaymentTransaction.TxStatus;
import flower_backend.entity.PaymentWebhookLog.WebhookProcessStatus;
import flower_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PaymentManagementService {

    private final PaymentTransactionRepository txRepository;
    private final PaymentWebhookLogRepository webhookLogRepository;
    private final PaymentAdjustmentLogRepository adjustmentLogRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    @Value("${payment.webhook.secret:FLOWERCORNER_PAYMENT_WEBHOOK_2026}")
    private String paymentWebhookSecret;

    private static final Pattern ORDER_CODE_PATTERN = Pattern.compile("(FC[A-Z0-9]{4,12}|ORD-[A-Z0-9-]+)", Pattern.CASE_INSENSITIVE);

    // ==================== 1. DANH SÁCH & TÌM KIẾM GIAO DỊCH ====================

    @Transactional
    public List<PaymentTransactionDto> getTransactions(
            String keyword,
            String statusFilter,
            String reconciliationFilter
    ) {
        syncMissingOrderTransactions();
        String kw = keyword != null ? keyword.trim().toLowerCase() : "";

        return txRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                .filter(tx -> statusFilter == null || statusFilter.isBlank() || "ALL".equalsIgnoreCase(statusFilter)
                        || tx.getStatus().name().equalsIgnoreCase(statusFilter))
                .filter(tx -> {
                    if (reconciliationFilter == null || reconciliationFilter.isBlank() || "ALL".equalsIgnoreCase(reconciliationFilter)) {
                        return true;
                    }
                    if ("ANOMALY".equalsIgnoreCase(reconciliationFilter)) {
                        return tx.getStatus() == TxStatus.FAILED
                                || tx.getReconciliationStatus() == ReconciliationStatus.UNDERPAID
                                || tx.getReconciliationStatus() == ReconciliationStatus.OVERPAID
                                || tx.getReconciliationStatus() == ReconciliationStatus.UNMATCHED;
                    }
                    return tx.getReconciliationStatus().name().equalsIgnoreCase(reconciliationFilter);
                })
                .map(this::toTxDto)
                .filter(dto -> kw.isEmpty()
                        || (dto.getOrderCode() != null && dto.getOrderCode().toLowerCase().contains(kw))
                        || (dto.getTransactionCode() != null && dto.getTransactionCode().toLowerCase().contains(kw))
                        || (dto.getCustomerName() != null && dto.getCustomerName().toLowerCase().contains(kw))
                        || (dto.getCustomerPhone() != null && dto.getCustomerPhone().toLowerCase().contains(kw)))
                .toList();
    }

    public PaymentDetailDto getTransactionDetail(Long id) {
        PaymentTransaction tx = txRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch #" + id));

        List<WebhookLogDto> wLogs = webhookLogRepository
                .findByExtractedOrderCodeOrderByReceivedAtDescIdDesc(tx.getOrderCode()).stream()
                .map(this::toWebhookLogDto)
                .toList();

        List<AdjustmentLogDto> aLogs = adjustmentLogRepository
                .findByTransactionIdOrderByCreatedAtDescIdDesc(tx.getId()).stream()
                .map(l -> AdjustmentLogDto.builder()
                        .id(l.getId())
                        .actionType(l.getActionType().name())
                        .previousStatus(l.getPreviousStatus())
                        .newStatus(l.getNewStatus())
                        .adjustmentAmount(l.getAdjustmentAmount())
                        .reason(l.getReason())
                        .performedBy(l.getPerformedBy())
                        .createdAt(l.getCreatedAt())
                        .build())
                .toList();

        return PaymentDetailDto.builder()
                .transaction(toTxDto(tx))
                .webhookLogs(wLogs)
                .adjustmentLogs(aLogs)
                .build();
    }

    public List<WebhookLogDto> getRecentWebhookLogs() {
        return webhookLogRepository.findTop100ByOrderByReceivedAtDescIdDesc().stream()
                .map(this::toWebhookLogDto)
                .toList();
    }

    // ==================== 2. ĐỐI SOÁT TỰ ĐỘNG QUA SEPAY / PAYOS WEBHOOK ====================

    @Transactional
    public PaymentTransactionDto processGatewayWebhook(
            String signatureHeader,
            String authorizationHeader,
            GatewayWebhookRequest req
    ) {
        String provider = (req.getProvider() != null && !req.getProvider().isBlank())
                ? req.getProvider().trim().toUpperCase()
                : "SEPAY";
        String rawJson = serializeWebhookPayload(req);
        String incomingSecret = extractWebhookSecret(signatureHeader, authorizationHeader);

        // 1. Xác thực chữ ký / API key từ SePay hoặc PayOS
        if (incomingSecret == null || !incomingSecret.equals(paymentWebhookSecret)) {
            webhookLogRepository.save(PaymentWebhookLog.builder()
                    .provider(provider)
                    .transactionCode(req.getTransactionCode())
                    .extractedOrderCode(req.getOrderCode())
                    .receivedAmount(req.getAmount())
                    .processStatus(WebhookProcessStatus.INVALID_SIGNATURE)
                    .signatureHeader(signatureHeader != null ? signatureHeader : authorizationHeader)
                    .rawPayload(rawJson)
                    .message("Từ chối webhook do sai chữ ký bảo mật / API Key")
                    .build());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chữ ký xác thực webhook thanh toán không hợp lệ.");
        }

        if (req.getTransactionCode() == null || req.getTransactionCode().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu mã giao dịch transactionCode từ cổng thanh toán.");
        }
        String txCode = req.getTransactionCode().trim().toUpperCase();

        // 2. Chống xử lý trùng lặp (Idempotency Check)
        Optional<PaymentTransaction> duplicateTx = txRepository.findByTransactionCode(txCode);
        if (duplicateTx.isPresent()) {
            PaymentTransaction existing = duplicateTx.get();
            webhookLogRepository.save(PaymentWebhookLog.builder()
                    .provider(provider)
                    .transactionCode(txCode)
                    .extractedOrderCode(existing.getOrderCode())
                    .receivedAmount(req.getAmount())
                    .processStatus(WebhookProcessStatus.DUPLICATE_IGNORED)
                    .signatureHeader(incomingSecret)
                    .rawPayload(rawJson)
                    .message("Bỏ qua webhook trùng lặp (Idempotent) cho giao dịch " + txCode)
                    .build());
            return toTxDto(existing);
        }

        // 3. Trích xuất mã đơn hàng từ orderCode hoặc nội dung chuyển khoản
        String resolvedOrderCode = resolveOrderCodeFromWebhook(req.getOrderCode(), req.getTransferContent());
        BigDecimal receivedAmt = req.getAmount() != null ? req.getAmount() : BigDecimal.ZERO;
        PaymentGateway gatewayEnum = "PAYOS".equals(provider) ? PaymentGateway.PAYOS : PaymentGateway.SEPAY;

        Optional<Order> orderOpt = resolvedOrderCode != null
                ? orderRepository.findByOrderCode(resolvedOrderCode)
                : Optional.empty();

        if (orderOpt.isEmpty()) {
            PaymentTransaction unmatched = txRepository.save(PaymentTransaction.builder()
                    .order(null)
                    .orderCode(resolvedOrderCode != null ? resolvedOrderCode : "UNKNOWN")
                    .transactionCode(txCode)
                    .gateway(gatewayEnum)
                    .paymentMethod("BANK_TRANSFER")
                    .expectedAmount(BigDecimal.ZERO)
                    .paidAmount(receivedAmt)
                    .status(TxStatus.FAILED)
                    .reconciliationStatus(ReconciliationStatus.UNMATCHED)
                    .bankAccountNo(req.getBankAccountNo())
                    .transferContent(req.getTransferContent())
                    .paidAt(LocalDateTime.now())
                    .build());

            webhookLogRepository.save(PaymentWebhookLog.builder()
                    .provider(provider)
                    .transactionCode(txCode)
                    .extractedOrderCode(resolvedOrderCode)
                    .receivedAmount(receivedAmt)
                    .processStatus(WebhookProcessStatus.ORDER_NOT_FOUND)
                    .signatureHeader(incomingSecret)
                    .rawPayload(rawJson)
                    .message("Không tìm thấy đơn hàng tương ứng với nội dung chuyển khoản")
                    .build());

            return toTxDto(unmatched);
        }

        Order order = orderOpt.get();
        BigDecimal expectedAmt = order.getFinalAmount() != null ? order.getFinalAmount() : BigDecimal.ZERO;

        // Xóa bản ghi PENDING mặc định của đơn hàng này (nếu có) để thay bằng giao dịch thật từ webhook
        txRepository.findFirstByOrderCodeOrderByIdDesc(order.getOrderCode())
                .filter(existing -> existing.getStatus() == TxStatus.PENDING && existing.getTransactionCode().startsWith("INIT-"))
                .ifPresent(txRepository::delete);

        // 4. Đối soát số tiền nhận được với giá trị đơn hàng
        TxStatus finalStatus;
        ReconciliationStatus reconStatus;
        String reconMsg;

        if ("FAILED".equalsIgnoreCase(req.getStatus())) {
            finalStatus = TxStatus.FAILED;
            reconStatus = ReconciliationStatus.UNRECONCILED;
            reconMsg = "Cổng thanh toán báo giao dịch thất bại";
        } else {
            int cmp = receivedAmt.compareTo(expectedAmt);
            if (cmp == 0) {
                finalStatus = TxStatus.SUCCESS;
                reconStatus = ReconciliationStatus.MATCHED;
                reconMsg = "Đối soát khớp 100% (" + receivedAmt.toPlainString() + "đ)";
                markOrderAsPaid(order);
            } else if (cmp < 0) {
                finalStatus = TxStatus.FAILED;
                reconStatus = ReconciliationStatus.UNDERPAID;
                reconMsg = "Thiếu tiền: Nhận " + receivedAmt.toPlainString() + "đ / Cần thu " + expectedAmt.toPlainString() + "đ";
            } else {
                finalStatus = TxStatus.SUCCESS;
                reconStatus = ReconciliationStatus.OVERPAID;
                reconMsg = "Chuyển dư tiền: Nhận " + receivedAmt.toPlainString() + "đ / Cần thu " + expectedAmt.toPlainString() + "đ";
                markOrderAsPaid(order);
            }
        }

        PaymentTransaction savedTx = txRepository.save(PaymentTransaction.builder()
                .order(order)
                .orderCode(order.getOrderCode())
                .transactionCode(txCode)
                .gateway(gatewayEnum)
                .paymentMethod(order.getPaymentMethod() != null ? order.getPaymentMethod().name() : "VIETQR")
                .expectedAmount(expectedAmt)
                .paidAmount(receivedAmt)
                .status(finalStatus)
                .reconciliationStatus(reconStatus)
                .bankAccountNo(req.getBankAccountNo())
                .transferContent(req.getTransferContent())
                .paidAt(LocalDateTime.now())
                .build());

        webhookLogRepository.save(PaymentWebhookLog.builder()
                .provider(provider)
                .transactionCode(txCode)
                .extractedOrderCode(order.getOrderCode())
                .receivedAmount(receivedAmt)
                .processStatus(WebhookProcessStatus.PROCESSED)
                .signatureHeader(incomingSecret)
                .rawPayload(rawJson)
                .message(reconMsg)
                .build());

        return toTxDto(savedTx);
    }

    // ==================== 3. QUY TRÌNH HOÀN TIỀN / ĐIỀU CHỈNH CÓ KIỂM SOÁT ====================

    @Transactional
    public PaymentTransactionDto executeControlledAdjustment(Long txId, ControlledAdjustmentRequest req) {
        if (req.getReason() == null || req.getReason().trim().length() < 5) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bắt buộc nhập lý do điều chỉnh/hoàn tiền rõ ràng (tối thiểu 5 ký tự).");
        }

        PaymentTransaction tx = txRepository.findById(txId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch #" + txId));

        AdjustmentAction action;
        try {
            action = AdjustmentAction.valueOf(req.getActionType().toUpperCase());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại quy trình điều chỉnh không hợp lệ.");
        }

        String oldStatus = tx.getStatus().name();
        BigDecimal adjAmount = req.getAdjustmentAmount() != null ? req.getAdjustmentAmount() : BigDecimal.ZERO;

        if (action == AdjustmentAction.REFUND) {
            if (tx.getStatus() != TxStatus.SUCCESS) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chỉ có thể thực hiện hoàn tiền cho giao dịch đã SUCCESS.");
            }
            if (adjAmount.compareTo(BigDecimal.ZERO) <= 0 || adjAmount.compareTo(tx.getPaidAmount()) > 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số tiền hoàn phải lớn hơn 0 và không vượt quá số tiền đã thanh toán.");
            }
            tx.setRefundedAmount(adjAmount);
            tx.setStatus(TxStatus.REFUNDED);
            if (tx.getOrder() != null) {
                try {
                    tx.getOrder().setPaymentStatus(Order.PaymentStatus.valueOf("REFUNDED"));
                    orderRepository.save(tx.getOrder());
                } catch (Exception ignored) {
                }
            }
        } else if (action == AdjustmentAction.RECONCILE_CONFIRM) {
            BigDecimal finalPaid = adjAmount.compareTo(BigDecimal.ZERO) > 0 ? adjAmount : tx.getExpectedAmount();
            tx.setPaidAmount(finalPaid);
            tx.setStatus(TxStatus.SUCCESS);
            tx.setReconciliationStatus(ReconciliationStatus.MATCHED);
            tx.setPaidAt(LocalDateTime.now());
            if (tx.getOrder() != null) {
                markOrderAsPaid(tx.getOrder());
            }
        } else if (action == AdjustmentAction.MARK_FAILED) {
            if (tx.getStatus() == TxStatus.SUCCESS) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không được phép đánh dấu lỗi trực tiếp giao dịch đã xác nhận SUCCESS. Hãy dùng quy trình Hoàn tiền (REFUND).");
            }
            tx.setStatus(TxStatus.FAILED);
        }

        tx.setUpdatedAt(LocalDateTime.now());
        PaymentTransaction saved = txRepository.save(tx);

        adjustmentLogRepository.save(PaymentAdjustmentLog.builder()
                .transaction(saved)
                .actionType(action)
                .previousStatus(oldStatus)
                .newStatus(saved.getStatus().name())
                .adjustmentAmount(adjAmount)
                .reason(req.getReason().trim())
                .performedBy(getCurrentOperatorName())
                .createdAt(LocalDateTime.now())
                .build());

        return toTxDto(saved);
    }

    // ==================== 4. XUẤT DỮ LIỆU ĐỐI SOÁT CSV ====================

    public byte[] exportReconciliationCsv(String statusFilter, String reconciliationFilter) {
        List<PaymentTransactionDto> rows = getTransactions(null, statusFilter, reconciliationFilter);
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("Ma Giao Dich,Ma Don Hang,Khach Hang,Cong Thanh Toan,So Tien Can Thu,So Tien Thuc Nhan,So Tien Hoan,Chenh Lech,Trang Thai,Ket Qua Doi Soat,Thoi Gian Thanh Toan\n");

        for (PaymentTransactionDto r : rows) {
            sb.append(escapeCsv(r.getTransactionCode())).append(',')
                    .append(escapeCsv(r.getOrderCode())).append(',')
                    .append(escapeCsv(r.getCustomerName())).append(',')
                    .append(escapeCsv(r.getGateway())).append(',')
                    .append(r.getExpectedAmount()).append(',')
                    .append(r.getPaidAmount()).append(',')
                    .append(r.getRefundedAmount()).append(',')
                    .append(r.getDiscrepancyAmount()).append(',')
                    .append(escapeCsv(r.getStatus())).append(',')
                    .append(escapeCsv(r.getReconciliationStatus())).append(',')
                    .append(escapeCsv(r.getPaidAt() != null ? r.getPaidAt().format(fmt) : "--"))
                    .append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ==================== HELPERS ====================

    private void syncMissingOrderTransactions() {
        List<Order> allOrders = orderRepository.findAll();
        for (Order o : allOrders) {
            if (txRepository.findFirstByOrderCodeOrderByIdDesc(o.getOrderCode()).isPresent()) {
                continue;
            }
            boolean isPaid = o.getPaymentStatus() != null && "PAID".equalsIgnoreCase(o.getPaymentStatus().name());
            BigDecimal expected = o.getFinalAmount() != null ? o.getFinalAmount() : BigDecimal.ZERO;

            txRepository.save(PaymentTransaction.builder()
                    .order(o)
                    .orderCode(o.getOrderCode())
                    .transactionCode("INIT-" + o.getOrderCode())
                    .gateway(o.getPaymentMethod() != null && "COD".equalsIgnoreCase(o.getPaymentMethod().name())
                            ? PaymentGateway.COD
                            : PaymentGateway.VIETQR)
                    .paymentMethod(o.getPaymentMethod() != null ? o.getPaymentMethod().name() : "VIETQR")
                    .expectedAmount(expected)
                    .paidAmount(isPaid ? expected : BigDecimal.ZERO)
                    .status(isPaid ? TxStatus.SUCCESS : TxStatus.PENDING)
                    .reconciliationStatus(isPaid ? ReconciliationStatus.MATCHED : ReconciliationStatus.UNRECONCILED)
                    .paidAt(isPaid ? o.getCreatedAt() : null)
                    .createdAt(o.getCreatedAt() != null ? o.getCreatedAt() : LocalDateTime.now())
                    .build());
        }
    }

    private void markOrderAsPaid(Order order) {
        try {
            order.setPaymentStatus(Order.PaymentStatus.valueOf("PAID"));
            orderRepository.save(order);
        } catch (Exception ignored) {
        }
    }

    private String resolveOrderCodeFromWebhook(String explicitCode, String transferContent) {
        if (explicitCode != null && !explicitCode.isBlank()) {
            return explicitCode.trim().toUpperCase();
        }
        if (transferContent != null && !transferContent.isBlank()) {
            Matcher m = ORDER_CODE_PATTERN.matcher(transferContent.toUpperCase());
            if (m.find()) {
                return m.group(1).toUpperCase();
            }
        }
        return null;
    }

    private String extractWebhookSecret(String sigHeader, String authHeader) {
        if (sigHeader != null && !sigHeader.isBlank()) return sigHeader.trim();
        if (authHeader != null && !authHeader.isBlank()) {
            String trimmed = authHeader.trim();
            if (trimmed.toLowerCase().startsWith("apikey ")) return trimmed.substring(7).trim();
            if (trimmed.toLowerCase().startsWith("bearer ")) return trimmed.substring(7).trim();
            return trimmed;
        }
        return null;
    }

    private PaymentTransactionDto toTxDto(PaymentTransaction tx) {
        Order o = tx.getOrder();
        BigDecimal expected = tx.getExpectedAmount() != null ? tx.getExpectedAmount() : BigDecimal.ZERO;
        BigDecimal paid = tx.getPaidAmount() != null ? tx.getPaidAmount() : BigDecimal.ZERO;

        return PaymentTransactionDto.builder()
                .id(tx.getId())
                .orderId(o != null ? o.getId() : null)
                .orderCode(tx.getOrderCode())
                .customerName(o != null ? o.getSenderName() : "Không xác định")
                .customerPhone(o != null ? o.getSenderPhone() : "--")
                .transactionCode(tx.getTransactionCode())
                .gateway(tx.getGateway().name())
                .paymentMethod(tx.getPaymentMethod())
                .expectedAmount(expected)
                .paidAmount(paid)
                .refundedAmount(tx.getRefundedAmount() != null ? tx.getRefundedAmount() : BigDecimal.ZERO)
                .discrepancyAmount(paid.subtract(expected))
                .status(tx.getStatus().name())
                .reconciliationStatus(tx.getReconciliationStatus().name())
                .bankAccountNo(tx.getBankAccountNo())
                .transferContent(tx.getTransferContent())
                .paidAt(tx.getPaidAt())
                .createdAt(tx.getCreatedAt())
                .build();
    }

    private WebhookLogDto toWebhookLogDto(PaymentWebhookLog l) {
        return WebhookLogDto.builder()
                .id(l.getId())
                .provider(l.getProvider())
                .transactionCode(l.getTransactionCode())
                .extractedOrderCode(l.getExtractedOrderCode())
                .receivedAmount(l.getReceivedAmount())
                .processStatus(l.getProcessStatus().name())
                .signatureHeader(l.getSignatureHeader())
                .rawPayload(l.getRawPayload())
                .message(l.getMessage())
                .receivedAt(l.getReceivedAt())
                .build();
    }

    private String serializeWebhookPayload(GatewayWebhookRequest req) {
        if (req == null) return "{}";
        return "{"
                + "\"provider\":" + jsonString(req.getProvider()) + ","
                + "\"transactionCode\":" + jsonString(req.getTransactionCode()) + ","
                + "\"orderCode\":" + jsonString(req.getOrderCode()) + ","
                + "\"transferContent\":" + jsonString(req.getTransferContent()) + ","
                + "\"amount\":" + (req.getAmount() != null ? req.getAmount().toPlainString() : "null") + ","
                + "\"bankAccountNo\":" + jsonString(req.getBankAccountNo()) + ","
                + "\"status\":" + jsonString(req.getStatus())
                + "}";
    }

    private String jsonString(String val) {
        if (val == null) return "null";
        return "\"" + val.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private String escapeCsv(String val) {
        if (val == null) return "";
        return "\"" + val.replace("\"", "\"\"") + "\"";
    }

    private String getCurrentOperatorName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return "Quản trị viên";
        if (auth.getPrincipal() instanceof User u) return u.getFullName();
        return userRepository.findByEmail(auth.getName()).map(User::getFullName).orElse("Quản trị viên");
    }
}