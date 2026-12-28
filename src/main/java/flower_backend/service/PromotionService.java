package flower_backend.service;

import flower_backend.dto.PromotionDtos.*;
import flower_backend.entity.*;
import flower_backend.entity.FlashSaleItem.TargetType;
import flower_backend.entity.Voucher.DiscountType;
import flower_backend.entity.Voucher.RecurrenceType;
import flower_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PromotionService {

    private final VoucherRepository voucherRepository;
    private final FlashSaleRepository flashSaleRepository;
    private final VoucherUsageLogRepository usageLogRepository;
    private final ProductRepository productRepository;

    // ==================== 1. QUẢN LÝ VOUCHER ====================

    public List<VoucherDto> getAllVouchers(String keyword) {
        String kw = keyword != null ? keyword.trim().toLowerCase() : "";
        LocalDateTime now = LocalDateTime.now();
        return voucherRepository.findAllByOrderByIdDesc().stream()
                .filter(v -> kw.isEmpty()
                        || v.getCode().toLowerCase().contains(kw)
                        || (v.getDescription() != null && v.getDescription().toLowerCase().contains(kw)))
                .map(v -> toVoucherDto(v, now))
                .toList();
    }

    @Transactional
    public VoucherDto createVoucher(SaveVoucherRequest req) {
        String cleanCode = normalizeCode(req.getCode());
        if (voucherRepository.findByCodeIgnoreCase(cleanCode).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã voucher '" + cleanCode + "' đã tồn tại.");
        }
        validateDiscountInputs(req.getDiscountType(), req.getDiscountValue(), req.getUsageLimit());

        Voucher voucher = Voucher.builder()
                .code(cleanCode)
                .description(req.getDescription())
                .discountType(parseDiscountType(req.getDiscountType()))
                .discountValue(req.getDiscountValue())
                .maxDiscountAmount(req.getMaxDiscountAmount())
                .minOrderValue(req.getMinOrderValue() != null ? req.getMinOrderValue() : BigDecimal.ZERO)
                .usageLimit(req.getUsageLimit() != null ? req.getUsageLimit() : 100)
                .usedCount(0)
                .startsAt(req.getStartsAt() != null ? req.getStartsAt() : LocalDateTime.now())
                .expiredAt(req.getExpiredAt())
                .recurrenceType(parseRecurrenceType(req.getRecurrenceType()))
                .recurrenceDays(req.getRecurrenceDays())
                .startTimeOfDay(req.getStartTimeOfDay())
                .endTimeOfDay(req.getEndTimeOfDay())
                .isActive(req.getIsActive() != null ? req.getIsActive() : true)
                .build();

        return toVoucherDto(voucherRepository.save(voucher), LocalDateTime.now());
    }

    @Transactional
    public VoucherDto updateVoucher(Long id, SaveVoucherRequest req) {
        Voucher v = voucherRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy voucher #" + id));

        if (req.getCode() != null && !req.getCode().isBlank()) {
            String cleanCode = normalizeCode(req.getCode());
            voucherRepository.findByCodeIgnoreCase(cleanCode)
                    .filter(existing -> !Objects.equals(existing.getId(), id))
                    .ifPresent(existing -> {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã voucher '" + cleanCode + "' đã được dùng.");
                    });
            v.setCode(cleanCode);
        }
        validateDiscountInputs(req.getDiscountType(), req.getDiscountValue(), req.getUsageLimit());

        v.setDescription(req.getDescription());
        v.setDiscountType(parseDiscountType(req.getDiscountType()));
        v.setDiscountValue(req.getDiscountValue());
        v.setMaxDiscountAmount(req.getMaxDiscountAmount());
        v.setMinOrderValue(req.getMinOrderValue() != null ? req.getMinOrderValue() : BigDecimal.ZERO);
        if (req.getUsageLimit() != null) v.setUsageLimit(req.getUsageLimit());
        v.setStartsAt(req.getStartsAt());
        v.setExpiredAt(req.getExpiredAt());
        v.setRecurrenceType(parseRecurrenceType(req.getRecurrenceType()));
        v.setRecurrenceDays(req.getRecurrenceDays());
        v.setStartTimeOfDay(req.getStartTimeOfDay());
        v.setEndTimeOfDay(req.getEndTimeOfDay());
        if (req.getIsActive() != null) v.setIsActive(req.getIsActive());

        return toVoucherDto(voucherRepository.save(v), LocalDateTime.now());
    }

    @Transactional
    public VoucherDto toggleVoucher(Long id) {
        Voucher v = voucherRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy voucher #" + id));
        v.setIsActive(!Boolean.TRUE.equals(v.getIsActive()));
        return toVoucherDto(voucherRepository.save(v), LocalDateTime.now());
    }

    public List<VoucherUsageLogDto> getVoucherUsageLogs(Long voucherId) {
        List<VoucherUsageLog> logs = (voucherId != null)
                ? usageLogRepository.findByVoucherIdOrderByUsedAtDescIdDesc(voucherId)
                : usageLogRepository.findAllByOrderByUsedAtDescIdDesc();

        return logs.stream()
                .map(l -> VoucherUsageLogDto.builder()
                        .id(l.getId())
                        .voucherId(l.getVoucher().getId())
                        .voucherCode(l.getVoucherCode())
                        .orderId(l.getOrderId())
                        .orderCode(l.getOrderCode())
                        .customerName(l.getCustomerName())
                        .customerPhone(l.getCustomerPhone())
                        .orderAmount(l.getOrderAmount())
                        .discountAmount(l.getDiscountAmount())
                        .usedAt(l.getUsedAt())
                        .build())
                .toList();
    }

    // ==================== 2. QUẢN LÝ FLASH SALE & LỊCH TỰ ĐỘNG ====================

    public List<FlashSaleDto> getAllFlashSales() {
        LocalDateTime now = LocalDateTime.now();
        return flashSaleRepository.findAllByOrderByIdDesc().stream()
                .map(fs -> toFlashSaleDto(fs, now))
                .toList();
    }

    @Transactional
    public FlashSaleDto createFlashSale(SaveFlashSaleRequest req) {
        if (req.getName() == null || req.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập tên chương trình Flash Sale.");
        }
        if (req.getStartsAt() == null || req.getEndsAt() == null || !req.getEndsAt().isAfter(req.getStartsAt())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thời gian kết thúc Flash Sale phải sau thời gian bắt đầu.");
        }
        validateDiscountInputs(req.getDiscountType(), req.getDiscountValue(), 1);

        FlashSale fs = FlashSale.builder()
                .name(req.getName().trim())
                .description(req.getDescription())
                .discountType(parseDiscountType(req.getDiscountType()))
                .discountValue(req.getDiscountValue())
                .maxDiscountAmount(req.getMaxDiscountAmount())
                .startsAt(req.getStartsAt())
                .endsAt(req.getEndsAt())
                .recurrenceType(parseRecurrenceType(req.getRecurrenceType()))
                .recurrenceDays(req.getRecurrenceDays())
                .startTimeOfDay(req.getStartTimeOfDay())
                .endTimeOfDay(req.getEndTimeOfDay())
                .isActive(req.getIsActive() != null ? req.getIsActive() : true)
                .build();

        attachFlashSaleItems(fs, req.getItems());
        return toFlashSaleDto(flashSaleRepository.save(fs), LocalDateTime.now());
    }

    @Transactional
    public FlashSaleDto updateFlashSale(Long id, SaveFlashSaleRequest req) {
        FlashSale fs = flashSaleRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chương trình Flash Sale #" + id));

        if (req.getName() != null && !req.getName().isBlank()) fs.setName(req.getName().trim());
        fs.setDescription(req.getDescription());
        fs.setDiscountType(parseDiscountType(req.getDiscountType()));
        fs.setDiscountValue(req.getDiscountValue());
        fs.setMaxDiscountAmount(req.getMaxDiscountAmount());
        if (req.getStartsAt() != null) fs.setStartsAt(req.getStartsAt());
        if (req.getEndsAt() != null) fs.setEndsAt(req.getEndsAt());
        fs.setRecurrenceType(parseRecurrenceType(req.getRecurrenceType()));
        fs.setRecurrenceDays(req.getRecurrenceDays());
        fs.setStartTimeOfDay(req.getStartTimeOfDay());
        fs.setEndTimeOfDay(req.getEndTimeOfDay());
        if (req.getIsActive() != null) fs.setIsActive(req.getIsActive());

        fs.getItems().clear();
        attachFlashSaleItems(fs, req.getItems());
        return toFlashSaleDto(flashSaleRepository.save(fs), LocalDateTime.now());
    }

    @Transactional
    public FlashSaleDto toggleFlashSale(Long id) {
        FlashSale fs = flashSaleRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chương trình Flash Sale #" + id));
        fs.setIsActive(!Boolean.TRUE.equals(fs.getIsActive()));
        return toFlashSaleDto(flashSaleRepository.save(fs), LocalDateTime.now());
    }

    public List<TargetOptionDto> getAvailableFlashSaleTargets() {
        List<TargetOptionDto> options = new ArrayList<>();
        Set<String> seenCategories = new LinkedHashSet<>();

        for (Product p : productRepository.findAll()) {
            BigDecimal price = p.getPrice() != null ? p.getPrice() : BigDecimal.ZERO;
            options.add(TargetOptionDto.builder()
                    .targetType("PRODUCT")
                    .targetId(p.getId())
                    .targetName(p.getName())
                    .basePrice(price)
                    .build());

            String catName = resolveCategoryName(p);
            if (!catName.isBlank() && seenCategories.add(catName.toLowerCase())) {
                options.add(TargetOptionDto.builder()
                        .targetType("CATEGORY")
                        .targetId(null)
                        .targetName(catName)
                        .basePrice(null)
                        .build());
            }
        }
        return options;
    }

    // ==================== 3. KIỂM TRA & TÍNH GIẢM GIÁ PHÍA BACKEND ====================

    public DiscountPreviewResponse previewAndValidateVoucher(String rawCode, BigDecimal subtotal) {
        BigDecimal safeSubtotal = subtotal != null ? subtotal.max(BigDecimal.ZERO) : BigDecimal.ZERO;
        if (rawCode == null || rawCode.isBlank()) {
            return DiscountPreviewResponse.builder()
                    .valid(false)
                    .message("Vui lòng nhập mã giảm giá.")
                    .orderSubtotal(safeSubtotal)
                    .discountAmount(BigDecimal.ZERO)
                    .finalAmount(safeSubtotal)
                    .build();
        }

        String code = normalizeCode(rawCode);
        Optional<Voucher> opt = voucherRepository.findByCodeIgnoreCase(code);
        if (opt.isEmpty()) {
            return DiscountPreviewResponse.builder()
                    .valid(false)
                    .voucherCode(code)
                    .message("Mã voucher '" + code + "' không tồn tại.")
                    .orderSubtotal(safeSubtotal)
                    .discountAmount(BigDecimal.ZERO)
                    .finalAmount(safeSubtotal)
                    .build();
        }

        Voucher v = opt.get();
        String runtime = evaluateVoucherRuntimeStatus(v, LocalDateTime.now());
        if (!"ACTIVE_NOW".equals(runtime)) {
            String reason = switch (runtime) {
                case "DISABLED" -> "Mã giảm giá hiện đang tạm khóa.";
                case "SCHEDULED" -> "Mã giảm giá chưa đến thời gian bắt đầu áp dụng.";
                case "EXPIRED" -> "Mã giảm giá đã hết hạn sử dụng.";
                case "EXHAUSTED" -> "Mã giảm giá đã hết lượt sử dụng.";
                case "OUTSIDE_WINDOW" -> "Mã giảm giá chỉ áp dụng trong khung giờ/ngày khuyến mãi quy định.";
                default -> "Mã giảm giá không khả dụng.";
            };
            return DiscountPreviewResponse.builder()
                    .valid(false)
                    .voucherCode(v.getCode())
                    .message(reason)
                    .orderSubtotal(safeSubtotal)
                    .discountAmount(BigDecimal.ZERO)
                    .finalAmount(safeSubtotal)
                    .build();
        }

        BigDecimal minOrder = v.getMinOrderValue() != null ? v.getMinOrderValue() : BigDecimal.ZERO;
        if (safeSubtotal.compareTo(minOrder) < 0) {
            return DiscountPreviewResponse.builder()
                    .valid(false)
                    .voucherCode(v.getCode())
                    .message("Đơn hàng tối thiểu " + minOrder.toPlainString() + "đ để áp dụng mã " + v.getCode() + ".")
                    .orderSubtotal(safeSubtotal)
                    .discountAmount(BigDecimal.ZERO)
                    .finalAmount(safeSubtotal)
                    .build();
        }

        BigDecimal discount = computeDiscountAmount(v.getDiscountType(), v.getDiscountValue(), v.getMaxDiscountAmount(), safeSubtotal);
        BigDecimal finalAmt = safeSubtotal.subtract(discount).max(BigDecimal.ZERO);

        return DiscountPreviewResponse.builder()
                .valid(true)
                .voucherCode(v.getCode())
                .message("Áp dụng thành công mã " + v.getCode())
                .orderSubtotal(safeSubtotal)
                .discountAmount(discount)
                .finalAmount(finalAmt)
                .build();
    }

    @Transactional
    public BigDecimal consumeVoucherForOrder(
            String rawCode,
            BigDecimal subtotal,
            Long orderId,
            String orderCode,
            String customerName,
            String customerPhone
    ) {
        if (rawCode == null || rawCode.isBlank()) return BigDecimal.ZERO;
        DiscountPreviewResponse check = previewAndValidateVoucher(rawCode, subtotal);
        if (!check.isValid()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, check.getMessage());
        }

        Voucher v = voucherRepository.findByCodeIgnoreCase(check.getVoucherCode())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã voucher không hợp lệ."));

        v.setUsedCount((v.getUsedCount() != null ? v.getUsedCount() : 0) + 1);
        voucherRepository.save(v);

        usageLogRepository.save(VoucherUsageLog.builder()
                .voucher(v)
                .voucherCode(v.getCode())
                .orderId(orderId)
                .orderCode(orderCode != null ? orderCode : "ORD-NEW")
                .customerName(customerName)
                .customerPhone(customerPhone)
                .orderAmount(subtotal)
                .discountAmount(check.getDiscountAmount())
                .usedAt(LocalDateTime.now())
                .build());

        return check.getDiscountAmount();
    }

    // ==================== HELPERS ====================

    private BigDecimal computeDiscountAmount(
            DiscountType type,
            BigDecimal value,
            BigDecimal maxCap,
            BigDecimal subtotal
    ) {
        if (value == null || subtotal == null || subtotal.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal rawDiscount;
        if (type == DiscountType.PERCENTAGE) {
            rawDiscount = subtotal.multiply(value)
                    .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
            if (maxCap != null && maxCap.compareTo(BigDecimal.ZERO) > 0 && rawDiscount.compareTo(maxCap) > 0) {
                rawDiscount = maxCap;
            }
        } else {
            rawDiscount = value;
        }
        return rawDiscount.min(subtotal).max(BigDecimal.ZERO);
    }

    private String evaluateVoucherRuntimeStatus(Voucher v, LocalDateTime now) {
        if (!Boolean.TRUE.equals(v.getIsActive())) return "DISABLED";
        int limit = v.getUsageLimit() != null ? v.getUsageLimit() : 0;
        int used = v.getUsedCount() != null ? v.getUsedCount() : 0;
        if (limit > 0 && used >= limit) return "EXHAUSTED";
        if (v.getStartsAt() != null && now.isBefore(v.getStartsAt())) return "SCHEDULED";
        if (v.getExpiredAt() != null && now.isAfter(v.getExpiredAt())) return "EXPIRED";
        if (!matchesRecurrenceWindow(v.getRecurrenceType(), v.getRecurrenceDays(), v.getStartTimeOfDay(), v.getEndTimeOfDay(), now)) {
            return "OUTSIDE_WINDOW";
        }
        return "ACTIVE_NOW";
    }

    private String evaluateFlashSaleRuntimeStatus(FlashSale fs, LocalDateTime now) {
        if (!Boolean.TRUE.equals(fs.getIsActive())) return "DISABLED";
        if (now.isBefore(fs.getStartsAt())) return "SCHEDULED";
        if (now.isAfter(fs.getEndsAt())) return "ENDED";
        if (!matchesRecurrenceWindow(fs.getRecurrenceType(), fs.getRecurrenceDays(), fs.getStartTimeOfDay(), fs.getEndTimeOfDay(), now)) {
            return "OUTSIDE_WINDOW";
        }
        return "LIVE_NOW";
    }

    private boolean matchesRecurrenceWindow(
            RecurrenceType type,
            String daysCsv,
            String startStr,
            String endStr,
            LocalDateTime now
    ) {
        if (type == null || type == RecurrenceType.NONE) return true;

        if (type == RecurrenceType.WEEKLY && daysCsv != null && !daysCsv.isBlank()) {
            String today = now.getDayOfWeek().name();
            Set<String> allowedDays = new HashSet<>();
            for (String token : daysCsv.split(",")) {
                allowedDays.add(token.trim().toUpperCase());
            }
            if (!allowedDays.contains(today)) return false;
        }

        if (startStr != null && !startStr.isBlank() && endStr != null && !endStr.isBlank()) {
            try {
                LocalTime start = LocalTime.parse(startStr.trim());
                LocalTime end = LocalTime.parse(endStr.trim());
                LocalTime current = now.toLocalTime();
                if (current.isBefore(start) || current.isAfter(end)) return false;
            } catch (Exception ignored) {
            }
        }
        return true;
    }

    private void attachFlashSaleItems(FlashSale fs, List<FlashSaleItemDto> items) {
        if (items == null) return;
        for (FlashSaleItemDto dto : items) {
            if (dto.getTargetName() == null || dto.getTargetName().isBlank()) continue;
            TargetType tType = "CATEGORY".equalsIgnoreCase(dto.getTargetType())
                    ? TargetType.CATEGORY
                    : TargetType.PRODUCT;
            fs.getItems().add(FlashSaleItem.builder()
                    .flashSale(fs)
                    .targetType(tType)
                    .targetId(dto.getTargetId())
                    .targetName(dto.getTargetName().trim())
                    .stockLimit(dto.getStockLimit())
                    .soldCount(dto.getSoldCount() != null ? dto.getSoldCount() : 0)
                    .build());
        }
    }

    private VoucherDto toVoucherDto(Voucher v, LocalDateTime now) {
        return VoucherDto.builder()
                .id(v.getId())
                .code(v.getCode())
                .description(v.getDescription())
                .discountType(v.getDiscountType().name())
                .discountValue(v.getDiscountValue())
                .maxDiscountAmount(v.getMaxDiscountAmount())
                .minOrderValue(v.getMinOrderValue())
                .usageLimit(v.getUsageLimit())
                .usedCount(v.getUsedCount())
                .startsAt(v.getStartsAt())
                .expiredAt(v.getExpiredAt())
                .recurrenceType(v.getRecurrenceType() != null ? v.getRecurrenceType().name() : "NONE")
                .recurrenceDays(v.getRecurrenceDays())
                .startTimeOfDay(v.getStartTimeOfDay())
                .endTimeOfDay(v.getEndTimeOfDay())
                .isActive(v.getIsActive())
                .runtimeStatus(evaluateVoucherRuntimeStatus(v, now))
                .build();
    }

    private FlashSaleDto toFlashSaleDto(FlashSale fs, LocalDateTime now) {
        List<FlashSaleItemDto> itemDtos = fs.getItems() == null ? List.of() : fs.getItems().stream()
                .map(it -> FlashSaleItemDto.builder()
                        .id(it.getId())
                        .targetType(it.getTargetType().name())
                        .targetId(it.getTargetId())
                        .targetName(it.getTargetName())
                        .stockLimit(it.getStockLimit())
                        .soldCount(it.getSoldCount())
                        .build())
                .toList();

        return FlashSaleDto.builder()
                .id(fs.getId())
                .name(fs.getName())
                .description(fs.getDescription())
                .discountType(fs.getDiscountType().name())
                .discountValue(fs.getDiscountValue())
                .maxDiscountAmount(fs.getMaxDiscountAmount())
                .startsAt(fs.getStartsAt())
                .endsAt(fs.getEndsAt())
                .recurrenceType(fs.getRecurrenceType() != null ? fs.getRecurrenceType().name() : "NONE")
                .recurrenceDays(fs.getRecurrenceDays())
                .startTimeOfDay(fs.getStartTimeOfDay())
                .endTimeOfDay(fs.getEndTimeOfDay())
                .isActive(fs.getIsActive())
                .runtimeStatus(evaluateFlashSaleRuntimeStatus(fs, now))
                .items(itemDtos)
                .build();
    }

    private String resolveCategoryName(Product p) {
        try {
            Object cat = p.getClass().getMethod("getCategory").invoke(p);
            if (cat == null) return "";
            if (cat instanceof String s) return s;
            Object name = cat.getClass().getMethod("getName").invoke(cat);
            return name != null ? name.toString() : "";
        } catch (Exception e) {
            return "";
        }
    }

    private String normalizeCode(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã voucher không được để trống.");
        }
        return raw.trim().toUpperCase().replaceAll("\\s+", "");
    }

    private void validateDiscountInputs(String type, BigDecimal value, Integer limit) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá trị giảm giá phải lớn hơn 0.");
        }
        if ("PERCENTAGE".equalsIgnoreCase(type) && value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giảm theo phần trăm không được vượt quá 100%.");
        }
        if (limit != null && limit <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số lượt sử dụng tối đa phải lớn hơn 0.");
        }
    }

    private DiscountType parseDiscountType(String raw) {
        if ("PERCENTAGE".equalsIgnoreCase(raw)) return DiscountType.PERCENTAGE;
        return DiscountType.FIXED_AMOUNT;
    }

    private RecurrenceType parseRecurrenceType(String raw) {
        if ("DAILY".equalsIgnoreCase(raw)) return RecurrenceType.DAILY;
        if ("WEEKLY".equalsIgnoreCase(raw)) return RecurrenceType.WEEKLY;
        return RecurrenceType.NONE;
    }
}