package flower_backend.controller;

import flower_backend.dto.OrderRequest;
import flower_backend.dto.OrderResponse;
import flower_backend.entity.Order;
import flower_backend.repository.OrderRepository;
import flower_backend.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final OrderRepository orderRepository;

    @PostMapping
    public ResponseEntity<OrderResponse> placeOrder(@RequestBody OrderRequest request) {
        return ResponseEntity.ok(orderService.createOrder(request));
    }

    @GetMapping("/track/{orderCode}")
    public ResponseEntity<Order> trackOrder(@PathVariable String orderCode) {
        return orderRepository.findByOrderCode(orderCode.trim().toUpperCase())
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{orderCode}/approve-photo")
    public ResponseEntity<Order> approvePhoto(@PathVariable String orderCode) {
        return ResponseEntity.ok(orderService.approvePreviewByCustomer(orderCode));
    }
}