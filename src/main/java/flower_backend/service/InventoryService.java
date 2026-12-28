package flower_backend.service;

import flower_backend.dto.InventoryDtos.*;
import flower_backend.entity.*;
import flower_backend.entity.InventoryItem.MaterialCategory;
import flower_backend.entity.InventoryTransaction.TransactionType;
import flower_backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryService {

    private final InventoryItemRepository itemRepository;
    private final InventoryTransactionRepository transactionRepository;
    private final ProductMaterialRepository productMaterialRepository;
    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    // ==================== 1. DANH SÁCH & THÊM / SỬA NGUYÊN LIỆU ====================

    public List<InventoryItemDto> getAllItems(String keyword, String category, boolean onlyAlert) {
        String kw = keyword != null ? keyword.trim().toLowerCase() : "";

        return itemRepository.findByIsActiveTrueOrderByNameAsc().stream()
                .map(this::toItemDto)
                .filter(dto -> kw.isEmpty()
                        || dto.getName().toLowerCase().contains(kw)
                        || dto.getSku().toLowerCase().contains(kw)
                        || (dto.getSupplierName() != null && dto.getSupplierName().toLowerCase().contains(kw)))
                .filter(dto -> category == null || category.isBlank() || "ALL".equalsIgnoreCase(category)
                        || dto.getCategory().equalsIgnoreCase(category))
                .filter(dto -> !onlyAlert || dto.isLowStock() || dto.isExpiringSoon() || dto.isExpired())
                .toList();
    }

    @Transactional
    public InventoryItemDto createItem(UpsertInventoryItemRequest req) {
        if (req.getName() == null || req.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên nguyên liệu không được để trống.");
        }
        if (req.getSku() == null || req.getSku().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã vật tư (SKU) không được để trống.");
        }
        String cleanSku = req.getSku().trim().toUpperCase();
        if (itemRepository.existsBySkuIgnoreCase(cleanSku)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã vật tư '" + cleanSku + "' đã tồn tại.");
        }

        BigDecimal initialStock = req.getInitialStock() != null ? req.getInitialStock() : BigDecimal.ZERO;
        if (initialStock.compareTo(BigDecimal.ZERO) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số lượng tồn ban đầu không được âm.");
        }

        InventoryItem item = InventoryItem.builder()
                .sku(cleanSku)
                .name(req.getName().trim())
                .category(parseCategory(req.getCategory()))
                .unit(req.getUnit() != null && !req.getUnit().isBlank() ? req.getUnit().trim() : "cành")
                .currentStock(initialStock)
                .minStockLevel(req.getMinStockLevel() != null ? req.getMinStockLevel() : new BigDecimal("10"))
                .unitCost(req.getUnitCost() != null ? req.getUnitCost() : BigDecimal.ZERO)
                .supplierName(req.getSupplierName())
                .supplierPhone(req.getSupplierPhone())
                .lastImportDate(req.getLastImportDate() != null ? req.getLastImportDate() : LocalDate.now())
                .expiryDate(req.getExpiryDate())
                .notes(req.getNotes())
                .isActive(true)
                .build();

        InventoryItem saved = itemRepository.save(item);

        // Nếu có số lượng tồn đầu kỳ > 0, bắt buộc tạo giao dịch lịch sử
        if (initialStock.compareTo(BigDecimal.ZERO) > 0) {
            User operator = getCurrentUserOrNull();
            recordTransaction(
                    saved,
                    TransactionType.IMPORT,
                    initialStock,
                    BigDecimal.ZERO,
                    initialStock,
                    saved.getUnitCost(),
                    saved.getSupplierName(),
                    saved.getExpiryDate(),
                    null,
                    "Khởi tạo tồn đầu kỳ khi thêm mới vật tư",
                    operator
            );
        }

        return toItemDto(saved);
    }

    @Transactional
    public InventoryItemDto updateItemMetadata(Long id, UpsertInventoryItemRequest req) {
        InventoryItem item = itemRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy nguyên liệu #" + id));

        if (req.getName() != null && !req.getName().isBlank()) {
            item.setName(req.getName().trim());
        }
        if (req.getCategory() != null) {
            item.setCategory(parseCategory(req.getCategory()));
        }
        if (req.getUnit() != null && !req.getUnit().isBlank()) {
            item.setUnit(req.getUnit().trim());
        }
        if (req.getMinStockLevel() != null) {
            item.setMinStockLevel(req.getMinStockLevel());
        }
        if (req.getUnitCost() != null) {
            item.setUnitCost(req.getUnitCost());
        }
        item.setSupplierName(req.getSupplierName());
        item.setSupplierPhone(req.getSupplierPhone());
        item.setLastImportDate(req.getLastImportDate());
        item.setExpiryDate(req.getExpiryDate());
        item.setNotes(req.getNotes());

        return toItemDto(itemRepository.save(item));
    }

    // ==================== 2. NHẬP KHO, XUẤT KHO & ĐIỀU CHỈNH CÓ LÝ DO ====================

    @Transactional
    public InventoryTransactionDto recordStockMovement(StockMovementRequest req) {
        if (req.getItemId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn nguyên liệu.");
        }
        if (req.getReason() == null || req.getReason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bắt buộc nhập lý do / diễn giải cho giao dịch kho.");
        }
        if (req.getQuantity() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng nhập số lượng hợp lệ.");
        }

        User operator = getCurrentUserOrNull();
        String role = operator != null && operator.getRole() != null ? operator.getRole().name() : "";

        TransactionType type = parseTransactionType(req.getTransactionType());

        // Bảo mật: Chỉ ADMIN mới được tạo phiếu điều chỉnh kiểm kê
        if (type == TransactionType.ADJUSTMENT && !"ADMIN".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ Quản trị viên (ADMIN) mới có quyền điều chỉnh tồn kho kiểm kê.");
        }

        InventoryItem item = itemRepository.findById(req.getItemId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy vật tư trong kho."));

        BigDecimal before = item.getCurrentStock();
        BigDecimal delta;
        BigDecimal after;

        switch (type) {
            case IMPORT -> {
                if (req.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số lượng nhập kho phải lớn hơn 0.");
                }
                delta = req.getQuantity();
                after = before.add(delta);

                item.setLastImportDate(LocalDate.now());
                if (req.getUnitCost() != null && req.getUnitCost().compareTo(BigDecimal.ZERO) > 0) {
                    item.setUnitCost(req.getUnitCost());
                }
                if (req.getSupplierName() != null && !req.getSupplierName().isBlank()) {
                    item.setSupplierName(req.getSupplierName().trim());
                }
                if (req.getExpiryDate() != null) {
                    item.setExpiryDate(req.getExpiryDate());
                }
            }
            case EXPORT -> {
                if (req.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số lượng xuất kho phải lớn hơn 0.");
                }
                if (before.compareTo(req.getQuantity()) < 0) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Tồn kho không đủ để xuất! Hiện còn: " + before + " " + item.getUnit()
                    );
                }
                delta = req.getQuantity().negate();
                after = before.add(delta);
            }
            case ADJUSTMENT -> {
                // req.getQuantity() là số lượng tồn thực tế sau kiểm kê
                if (req.getQuantity().compareTo(BigDecimal.ZERO) < 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tồn kho thực tế sau điều chỉnh không được nhỏ hơn 0.");
                }
                after = req.getQuantity();
                delta = after.subtract(before);
                if (delta.compareTo(BigDecimal.ZERO) == 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số lượng thực tế trùng khớp với tồn hệ thống, không có biến động.");
                }
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại phiếu kho không hợp lệ.");
        }

        item.setCurrentStock(after);
        itemRepository.save(item);

        InventoryTransaction tx = recordTransaction(
                item,
                type,
                delta,
                before,
                after,
                req.getUnitCost() != null ? req.getUnitCost() : item.getUnitCost(),
                req.getSupplierName() != null ? req.getSupplierName() : item.getSupplierName(),
                req.getExpiryDate(),
                req.getReferenceOrderCode(),
                req.getReason().trim(),
                operator
        );

        return toTxDto(tx);
    }

    public List<InventoryTransactionDto> getTransactions(Long itemId) {
        List<InventoryTransaction> list = (itemId != null)
                ? transactionRepository.findByItemIdOrderByCreatedAtDescIdDesc(itemId)
                : transactionRepository.findTop150ByOrderByCreatedAtDescIdDesc();
        return list.stream().map(this::toTxDto).toList();
    }

    // ==================== 3. ĐỊNH MỨC NGUYÊN LIỆU MẪU HOA (BOM) ====================

    public ProductRecipeSummaryDto getProductRecipe(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mẫu hoa #" + productId));

        List<ProductMaterial> materials = productMaterialRepository.findByProductIdOrderByIdAsc(productId);
        List<ProductRecipeItemDto> itemDtos = new ArrayList<>();
        Integer minBuildable = null;

        for (ProductMaterial pm : materials) {
            InventoryItem inv = pm.getItem();
            int producible = 0;
            if (pm.getQuantityRequired() != null && pm.getQuantityRequired().compareTo(BigDecimal.ZERO) > 0) {
                producible = inv.getCurrentStock()
                        .divide(pm.getQuantityRequired(), 0, RoundingMode.FLOOR)
                        .intValue();
            }
            if (minBuildable == null || producible < minBuildable) {
                minBuildable = producible;
            }

            itemDtos.add(ProductRecipeItemDto.builder()
                    .id(pm.getId())
                    .itemId(inv.getId())
                    .itemSku(inv.getSku())
                    .itemName(inv.getName())
                    .unit(inv.getUnit())
                    .currentStock(inv.getCurrentStock())
                    .quantityRequired(pm.getQuantityRequired())
                    .maxProducibleUnits(producible)
                    .note(pm.getNote())
                    .build());
        }

        return ProductRecipeSummaryDto.builder()
                .productId(product.getId())
                .productName(product.getName())
                .productSku(product.getSku())
                .maxBuildableQuantity(minBuildable)
                .materials(itemDtos)
                .build();
    }

    @Transactional
    public ProductRecipeSummaryDto upsertProductRecipeItem(Long productId, SaveRecipeItemRequest req) {
        if (req.getItemId() == null || req.getQuantityRequired() == null
                || req.getQuantityRequired().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nguyên liệu và định mức tiêu hao phải lớn hơn 0.");
        }

        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mẫu hoa."));
        InventoryItem item = itemRepository.findById(req.getItemId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy nguyên liệu."));

        ProductMaterial pm = productMaterialRepository.findByProductIdAndItemId(productId, req.getItemId())
                .orElseGet(() -> ProductMaterial.builder()
                        .product(product)
                        .item(item)
                        .build());

        pm.setQuantityRequired(req.getQuantityRequired());
        pm.setNote(req.getNote());
        productMaterialRepository.save(pm);

        return getProductRecipe(productId);
    }

    @Transactional
    public ProductRecipeSummaryDto removeProductRecipeItem(Long productId, Long itemId) {
        productMaterialRepository.deleteByProductIdAndItemId(productId, itemId);
        return getProductRecipe(productId);
    }

    // ==================== 4. KIỂM TRA & TRỪ KHO THEO ĐỊNH MỨC ĐƠN HÀNG ====================

    public OrderStockCheckResult checkOrderStockAvailability(Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng #" + orderId));

        Map<Long, BigDecimal> requiredMap = new LinkedHashMap<>();
        Map<Long, InventoryItem> itemMap = new HashMap<>();

        if (order.getItems() != null) {
            for (OrderItem oi : order.getItems()) {
                if (oi.getProduct() == null) continue;
                int qty = oi.getQuantity() != null ? oi.getQuantity() : 1;
                List<ProductMaterial> recipe = productMaterialRepository.findByProductIdOrderByIdAsc(oi.getProduct().getId());
                for (ProductMaterial pm : recipe) {
                    InventoryItem inv = pm.getItem();
                    BigDecimal totalNeed = pm.getQuantityRequired().multiply(BigDecimal.valueOf(qty));
                    requiredMap.merge(inv.getId(), totalNeed, BigDecimal::add);
                    itemMap.put(inv.getId(), inv);
                }
            }
        }

        List<OrderMaterialRequirementDto> reqList = new ArrayList<>();
        boolean allSufficient = true;

        for (Map.Entry<Long, BigDecimal> entry : requiredMap.entrySet()) {
            InventoryItem inv = itemMap.get(entry.getKey());
            BigDecimal need = entry.getValue();
            BigDecimal available = inv.getCurrentStock();
            BigDecimal shortage = need.subtract(available).max(BigDecimal.ZERO);
            boolean enough = available.compareTo(need) >= 0;
            if (!enough) allSufficient = false;

            reqList.add(OrderMaterialRequirementDto.builder()
                    .itemId(inv.getId())
                    .itemSku(inv.getSku())
                    .itemName(inv.getName())
                    .unit(inv.getUnit())
                    .requiredTotal(need)
                    .availableStock(available)
                    .shortage(shortage)
                    .enough(enough)
                    .build());
        }

        return OrderStockCheckResult.builder()
                .orderId(order.getId())
                .orderCode(order.getOrderCode())
                .sufficient(allSufficient)
                .requirements(reqList)
                .build();
    }

    @Transactional
    public OrderStockCheckResult deductStockForOrder(Long orderId) {
        OrderStockCheckResult check = checkOrderStockAvailability(orderId);
        if (!check.isSufficient()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Không đủ nguyên liệu trong kho để xác nhận đơn #" + check.getOrderCode() + ". Vui lòng kiểm tra vật tư thiếu."
            );
        }

        User operator = getCurrentUserOrNull();
        for (OrderMaterialRequirementDto req : check.getRequirements()) {
            InventoryItem inv = itemRepository.findById(req.getItemId()).orElseThrow();
            BigDecimal before = inv.getCurrentStock();
            BigDecimal delta = req.getRequiredTotal().negate();
            BigDecimal after = before.add(delta);

            inv.setCurrentStock(after);
            itemRepository.save(inv);

            recordTransaction(
                    inv,
                    TransactionType.ORDER_DEDUCT,
                    delta,
                    before,
                    after,
                    inv.getUnitCost(),
                    null,
                    null,
                    check.getOrderCode(),
                    "Xuất kho theo định mức sản phẩm cho đơn hàng #" + check.getOrderCode(),
                    operator
            );
        }

        return check;
    }

    // ==================== HELPERS ====================

    private InventoryTransaction recordTransaction(
            InventoryItem item,
            TransactionType type,
            BigDecimal delta,
            BigDecimal before,
            BigDecimal after,
            BigDecimal unitCost,
            String supplierName,
            LocalDate expiryDate,
            String refOrderCode,
            String reason,
            User operator
    ) {
        String prefix = switch (type) {
            case IMPORT -> "PN";
            case EXPORT -> "PX";
            case ADJUSTMENT -> "DC";
            case ORDER_DEDUCT -> "DH";
        };
        String code = prefix + "-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyMMddHHmmss"))
                + "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();

        return transactionRepository.save(InventoryTransaction.builder()
                .transactionCode(code)
                .item(item)
                .transactionType(type)
                .quantityChange(delta)
                .stockBefore(before)
                .stockAfter(after)
                .unitCost(unitCost)
                .supplierName(supplierName)
                .expiryDate(expiryDate)
                .referenceOrderCode(refOrderCode)
                .reason(reason)
                .performedById(operator != null ? operator.getId() : null)
                .performedByName(operator != null ? operator.getFullName() : "Hệ thống")
                .performedByRole(operator != null && operator.getRole() != null ? operator.getRole().name() : "SYSTEM")
                .createdAt(LocalDateTime.now())
                .build());
    }

    private InventoryItemDto toItemDto(InventoryItem item) {
        LocalDate today = LocalDate.now();
        boolean lowStock = item.getCurrentStock().compareTo(item.getMinStockLevel()) <= 0;
        boolean expired = item.getExpiryDate() != null && item.getExpiryDate().isBefore(today);
        boolean expiringSoon = item.getExpiryDate() != null
                && !expired
                && !item.getExpiryDate().isAfter(today.plusDays(2));

        return InventoryItemDto.builder()
                .id(item.getId())
                .sku(item.getSku())
                .name(item.getName())
                .category(item.getCategory().name())
                .unit(item.getUnit())
                .currentStock(item.getCurrentStock())
                .minStockLevel(item.getMinStockLevel())
                .unitCost(item.getUnitCost())
                .supplierName(item.getSupplierName())
                .supplierPhone(item.getSupplierPhone())
                .lastImportDate(item.getLastImportDate())
                .expiryDate(item.getExpiryDate())
                .notes(item.getNotes())
                .lowStock(lowStock)
                .expiringSoon(expiringSoon)
                .expired(expired)
                .build();
    }

    private InventoryTransactionDto toTxDto(InventoryTransaction tx) {
        return InventoryTransactionDto.builder()
                .id(tx.getId())
                .transactionCode(tx.getTransactionCode())
                .itemId(tx.getItem().getId())
                .itemSku(tx.getItem().getSku())
                .itemName(tx.getItem().getName())
                .unit(tx.getItem().getUnit())
                .transactionType(tx.getTransactionType().name())
                .quantityChange(tx.getQuantityChange())
                .stockBefore(tx.getStockBefore())
                .stockAfter(tx.getStockAfter())
                .unitCost(tx.getUnitCost())
                .supplierName(tx.getSupplierName())
                .expiryDate(tx.getExpiryDate())
                .referenceOrderCode(tx.getReferenceOrderCode())
                .reason(tx.getReason())
                .performedByName(tx.getPerformedByName())
                .performedByRole(tx.getPerformedByRole())
                .createdAt(tx.getCreatedAt())
                .build();
    }

    private MaterialCategory parseCategory(String raw) {
        if (raw == null || raw.isBlank()) return MaterialCategory.FRESH_FLOWER;
        try {
            return MaterialCategory.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return MaterialCategory.FRESH_FLOWER;
        }
    }

    private TransactionType parseTransactionType(String raw) {
        if (raw == null || raw.isBlank()) return TransactionType.IMPORT;
        try {
            return TransactionType.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return TransactionType.IMPORT;
        }
    }

    private User getCurrentUserOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return null;
        if (auth.getPrincipal() instanceof User u) return u;
        return userRepository.findByEmail(auth.getName())
                .orElseGet(() -> userRepository.findAll().stream()
                        .filter(u -> u.getRole() != null && "ADMIN".equals(u.getRole().name()))
                        .findFirst()
                        .orElse(null));
    }
}