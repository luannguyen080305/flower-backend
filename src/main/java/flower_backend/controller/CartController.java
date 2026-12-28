package flower_backend.controller;

import flower_backend.dto.cart.CartPreviewRequest;
import flower_backend.dto.cart.CartPreviewResponse;
import flower_backend.service.CartService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/storefront/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @PostMapping("/preview")
    public ResponseEntity<CartPreviewResponse> previewCart(@RequestBody CartPreviewRequest request) {
        return ResponseEntity.ok(cartService.previewCart(request));
    }
}