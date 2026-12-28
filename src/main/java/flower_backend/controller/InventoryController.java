package flower_backend.controller;

import flower_backend.dto.InventoryDtos.*;
import flower_backend.service.InventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryService inventoryService;

    @GetMapping("/items")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<List<InventoryItemDto>> getItems(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "false") boolean onlyAlert
    ) {
        return ResponseEntity.ok(inventoryService.getAllItems(keyword, category, onlyAlert));
    }

    @PostMapping("/items")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<InventoryItemDto> createItem(@RequestBody UpsertInventoryItemRequest request) {
        return ResponseEntity.ok(inventoryService.createItem(request));
    }

    @PutMapping("/items/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<InventoryItemDto> updateItem(
            @PathVariable Long id,
            @RequestBody UpsertInventoryItemRequest request
    ) {
        return ResponseEntity.ok(inventoryService.updateItemMetadata(id, request));
    }

    // Nhập kho, Xuất kho & Điều chỉnh tồn kho (Service kiểm soát quyền ADJUSTMENT cho ADMIN)
    @PostMapping("/transactions")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<InventoryTransactionDto> createMovement(@RequestBody StockMovementRequest request) {
        return ResponseEntity.ok(inventoryService.recordStockMovement(request));
    }

    @GetMapping("/transactions")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<List<InventoryTransactionDto>> getTransactions(
            @RequestParam(required = false) Long itemId
    ) {
        return ResponseEntity.ok(inventoryService.getTransactions(itemId));
    }

    // --- Định mức nguyên liệu cho mẫu hoa (BOM) ---

    @GetMapping("/recipes/{productId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<ProductRecipeSummaryDto> getRecipe(@PathVariable Long productId) {
        return ResponseEntity.ok(inventoryService.getProductRecipe(productId));
    }

    @PostMapping("/recipes/{productId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductRecipeSummaryDto> saveRecipeItem(
            @PathVariable Long productId,
            @RequestBody SaveRecipeItemRequest request
    ) {
        return ResponseEntity.ok(inventoryService.upsertProductRecipeItem(productId, request));
    }

    @DeleteMapping("/recipes/{productId}/items/{itemId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductRecipeSummaryDto> deleteRecipeItem(
            @PathVariable Long productId,
            @PathVariable Long itemId
    ) {
        return ResponseEntity.ok(inventoryService.removeProductRecipeItem(productId, itemId));
    }

    // --- Kiểm tra & Xuất kho theo định mức đơn hàng ---

    @GetMapping("/orders/{orderId}/check")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<OrderStockCheckResult> checkOrderStock(@PathVariable Long orderId) {
        return ResponseEntity.ok(inventoryService.checkOrderStockAvailability(orderId));
    }

    @PostMapping("/orders/{orderId}/deduct")
    @PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
    public ResponseEntity<OrderStockCheckResult> deductOrderStock(@PathVariable Long orderId) {
        return ResponseEntity.ok(inventoryService.deductStockForOrder(orderId));
    }
}