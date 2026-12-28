package flower_backend.controller;

import flower_backend.dto.StorefrontDtos.*;
import flower_backend.service.StorefrontService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/storefront")
@RequiredArgsConstructor
public class PublicStorefrontController {

    private final StorefrontService storefrontService;

    @GetMapping("/home")
    public ResponseEntity<HomePageResponse> getHomePage() {
        return ResponseEntity.ok(storefrontService.getPublicHomePageData());
    }

    @GetMapping("/search")
    public ResponseEntity<List<PublicProductCardDto>> searchProducts(@RequestParam(required = false) String q) {
        return ResponseEntity.ok(storefrontService.searchPublicProducts(q));
    }

    @PostMapping("/newsletter")
    public ResponseEntity<Object> subscribeNewsletter(@RequestBody Map<String, String> body) {
        storefrontService.subscribeNewsletter(body.get("email"));
        return ResponseEntity.ok(Map.of("message", "Đăng ký nhận ưu đãi thành công! Cảm ơn bạn đã đồng hành cùng Do Florist."));
    }
}