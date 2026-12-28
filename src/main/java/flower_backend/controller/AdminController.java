package flower_backend.controller;

import flower_backend.entity.Order;
import flower_backend.entity.Product;
import flower_backend.repository.OrderRepository;
import flower_backend.repository.ProductRepository;
import flower_backend.service.CloudinaryService;
import flower_backend.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final OrderService orderService;
    private final CloudinaryService cloudinaryService;

    // Lấy danh sách đơn sắp xếp theo giờ giao gấp (SLA) cho bảng Kanban
    @GetMapping("/orders")
    public List<Order> getAllOrders(@RequestParam(required = false) Order.OrderStatus status) {
        if (status != null) {
            return orderRepository.findByStatusOrderByDeliveryTimeAsc(status);
        }
        return orderRepository.findAllByOrderByDeliveryTimeAsc();
    }

    // Đổi trạng thái đơn hàng 1-click trên Kanban
    @PutMapping("/orders/{id}/status")
    public ResponseEntity<Order> updateStatus(@PathVariable Long id, @RequestParam Order.OrderStatus status) {
        return orderRepository.findById(id).map(order -> {
            order.setStatus(status);
            if (status == Order.OrderStatus.COMPLETED && order.getPaymentMethod() == Order.PaymentMethod.COD) {
                order.setPaymentStatus(Order.PaymentStatus.PAID);
            }
            return ResponseEntity.ok(orderRepository.save(order));
        }).orElse(ResponseEntity.notFound().build());
    }

    // Upload file ảnh thực tế lên Cloudinary (dùng chung cho Sản phẩm & Ảnh Florist duyệt hoa)
    @PostMapping("/upload")
    public Map<String, String> uploadImage(@RequestParam("file") MultipartFile file) {
        String fileUrl = cloudinaryService.uploadImage(file, "do-florist/uploads");
        return Map.of("url", fileUrl);
    }

    // Florist gắn ảnh duyệt vào đơn hàng
    @PostMapping("/orders/{id}/preview")
    public ResponseEntity<Order> attachOrderPreview(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(orderService.uploadFloristPreview(id, body.get("photoUrl")));
    }

    // Thêm nhanh sản phẩm mới
    @PostMapping("/products")
    public Product createProduct(@RequestBody Product product) {
        return productRepository.save(product);
    }
}