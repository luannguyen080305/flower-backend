package flower_backend.config;

import flower_backend.entity.*;
import flower_backend.repository.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final WishTemplateRepository wishTemplateRepository;
    private final VoucherRepository voucherRepository;
    private final OrderRepository orderRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional
    public void run(String... args) {
        if (categoryRepository.count() == 0) {
            Category sinhNhat = categoryRepository.save(Category.builder().name("Hoa Sinh Nhật").slug("hoa-sinh-nhat").type(Category.CategoryType.OCCASION).build());
            Category khaiTruong = categoryRepository.save(Category.builder().name("Hoa Khai Trương").slug("hoa-khai-truong").type(Category.CategoryType.OCCASION).build());
            Category tinhYeu = categoryRepository.save(Category.builder().name("Hoa Tình Yêu").slug("hoa-tinh-yeu").type(Category.CategoryType.OCCASION).build());

            Category boHoa = categoryRepository.save(Category.builder().name("Bó Hoa").slug("bo-hoa").type(Category.CategoryType.DESIGN).build());
            Category keHoa = categoryRepository.save(Category.builder().name("Kệ Hoa").slug("ke-hoa").type(Category.CategoryType.DESIGN).build());

            Category hoaHong = categoryRepository.save(Category.builder().name("Hoa Hồng").slug("hoa-hong").type(Category.CategoryType.FLOWER_TYPE).build());
            Category cucTana = categoryRepository.save(Category.builder().name("Cúc Tana").slug("cuc-tana").type(Category.CategoryType.FLOWER_TYPE).build());

            productRepository.saveAll(List.of(
                    Product.builder()
                            .name("Say Đắm - Bó Hồng Đỏ Cao Cấp")
                            .slug("say-dam-bo-hong-do")
                            .price(new BigDecimal("620000"))
                            .salePrice(new BigDecimal("560000"))
                            .stock(20)
                            .deliverySla(Product.DeliverySla.FAST_90M)
                            .description("Bó hoa hồng đỏ Ecuador kết hợp lá bạc nhập khẩu, giao nhanh 90 phút.")
                            .thumbnailUrl("https://images.unsplash.com/photo-1518709268805-4e9042af9f23?w=600")
                            .isActive(true)
                            .categories(Set.of(sinhNhat, tinhYeu, boHoa, hoaHong))
                            .build(),
                    Product.builder()
                            .name("Little Tana - Bó Cúc Tana Tinh Khôi")
                            .slug("little-tana")
                            .price(new BigDecimal("410000"))
                            .salePrice(new BigDecimal("370000"))
                            .stock(15)
                            .deliverySla(Product.DeliverySla.FAST_90M)
                            .description("Cúc Tana trắng muốt nhẹ nhàng, tặng kèm thiệp thiết kế miễn phí.")
                            .thumbnailUrl("https://images.unsplash.com/photo-1526047932273-341f2a7631f9?w=600")
                            .isActive(true)
                            .categories(Set.of(sinhNhat, boHoa, cucTana))
                            .build(),
                    Product.builder()
                            .name("Kệ Hoa Khai Trương - Vang Danh")
                            .slug("ke-hoa-khai-truong-vang-danh")
                            .price(new BigDecimal("1520000"))
                            .salePrice(new BigDecimal("1370000"))
                            .stock(10)
                            .deliverySla(Product.DeliverySla.FAST_90M)
                            .description("Kệ hoa 2 tầng tone đỏ vàng sang trọng, tặng kèm băng rôn chúc mừng.")
                            .thumbnailUrl("https://images.unsplash.com/photo-1561181286-d3fee7d55364?w=600")
                            .isActive(true)
                            .categories(Set.of(khaiTruong, keHoa))
                            .build()
            ));
        }

        // Bổ sung 2 sản phẩm tồn kho thấp (stock <= 10) để hiển thị cảnh báo kho trên Dashboard
        if (productRepository.count() <= 3) {
            List<Category> cats = categoryRepository.findAll();
            Set<Category> defaultCats = cats.isEmpty() ? Set.of() : Set.of(cats.get(0));

            productRepository.saveAll(List.of(
                    Product.builder()
                            .name("Nắng Mai - Bó Hướng Dương Tốt Nghiệp")
                            .slug("nang-mai-bo-huong-duong")
                            .price(new BigDecimal("480000"))
                            .salePrice(new BigDecimal("450000"))
                            .stock(4)
                            .deliverySla(Product.DeliverySla.FAST_90M)
                            .description("Hoa hướng dương rực rỡ chúc mừng tốt nghiệp và khởi đầu mới.")
                            .thumbnailUrl("https://images.unsplash.com/photo-1597848212624-a19eb35e2651?w=600")
                            .isActive(true)
                            .categories(defaultCats)
                            .build(),
                    Product.builder()
                            .name("Mây Trắng - Bó Baby Hà Lan Nhập Khẩu")
                            .slug("may-trang-bo-baby-ha-lan")
                            .price(new BigDecimal("390000"))
                            .salePrice(new BigDecimal("350000"))
                            .stock(3)
                            .deliverySla(Product.DeliverySla.FAST_90M)
                            .description("Hoa baby trắng bồng bềnh gói giấy lụa Hàn Quốc tinh tế.")
                            .thumbnailUrl("https://images.unsplash.com/photo-1563241527-3004b7be0ffd?w=600")
                            .isActive(true)
                            .categories(defaultCats)
                            .build()
            ));
        }

        if (wishTemplateRepository.count() == 0) {
            wishTemplateRepository.saveAll(List.of(
                    WishTemplate.builder().occasionName("Sinh nhật").content("Chúc mừng sinh nhật! Chúc bạn tuổi mới luôn rạng rỡ, bình an và hạnh phúc viên mãn.").build(),
                    WishTemplate.builder().occasionName("Tình yêu").content("Cảm ơn em đã đến bên anh. Yêu em hôm nay và mãi mãi về sau!").build(),
                    WishTemplate.builder().occasionName("Khai trương").content("Chúc Mừng Khai Trương Hồng Phát - Mã Đáo Thành Công - Vạn Sự Như Ý!").build()
            ));
        }

        if (voucherRepository.count() == 0) {
            voucherRepository.save(Voucher.builder()
                    .code("CHAO50")
                    .discountType(Voucher.DiscountType.FIXED_AMOUNT)
                    .discountValue(new BigDecimal("50000"))
                    .minOrderValue(new BigDecimal("300000"))
                    .usageLimit(500)
                    .usedCount(0)
                    .expiredAt(LocalDateTime.now().plusMonths(6))
                    .isActive(true)
                    .build());
        }

        if (userRepository.count() == 0) {
            userRepository.save(User.builder()
                    .fullName("Quản Trị Viên Shop Hoa")
                    .phone("0905000001")
                    .email("admin@flowercorner.vn")
                    .passwordHash(passwordEncoder.encode("admin123"))
                    .role(User.Role.ADMIN)
                    .membershipTier(User.MembershipTier.VIP)
                    .totalSpent(BigDecimal.ZERO)
                    .createdAt(LocalDateTime.now())
                    .build());
        }

        // Tạo thêm tài khoản Florist & Khách hàng mẫu nếu chưa tồn tại
        if (!userRepository.existsByEmail("florist@flowercorner.vn") && !userRepository.existsByPhone("0905000002")) {
            userRepository.save(User.builder()
                    .fullName("Trần Minh Anh (Florist)")
                    .phone("0905000002")
                    .email("florist@flowercorner.vn")
                    .passwordHash(passwordEncoder.encode("florist123"))
                    .role(User.Role.FLORIST)
                    .membershipTier(User.MembershipTier.STANDARD)
                    .totalSpent(BigDecimal.ZERO)
                    .createdAt(LocalDateTime.now())
                    .build());
        }

        if (!userRepository.existsByEmail("khachhang@gmail.com") && !userRepository.existsByPhone("0905888999")) {
            userRepository.save(User.builder()
                    .fullName("Lê Thảo Vy")
                    .phone("0905888999")
                    .email("khachhang@gmail.com")
                    .passwordHash(passwordEncoder.encode("123456"))
                    .role(User.Role.CUSTOMER)
                    .membershipTier(User.MembershipTier.SILVER)
                    .totalSpent(new BigDecimal("1850000"))
                    .createdAt(LocalDateTime.now().minusDays(12))
                    .build());
        }

        // Tạo 10 đơn hàng mẫu chuẩn theo ENUM của bảng orders
        if (orderRepository.count() == 0) {
            seedSampleOrders();
        }
    }

    private void seedSampleOrders() {
        List<Product> products = productRepository.findAll();
        if (products.isEmpty()) return;

        User customer = userRepository.findAll().stream()
                .filter(u -> u.getRole() == User.Role.CUSTOMER)
                .findFirst()
                .orElse(null);

        LocalDateTime now = LocalDateTime.now();

        // 1. Các đơn COMPLETED trong tháng (tính doanh thu tháng & cột biểu đồ)
        saveOrder("FC1001", "Lê Thảo Vy", "0905888999", "Nguyễn Ngọc Đông Nhi", "0905111222",
                "120 Nguyễn Văn Linh, Hải Châu, Đà Nẵng", "COMPLETED", "PAID", "VIETQR",
                now.minusDays(14), now.minusDays(14).plusHours(2), customer,
                List.of(new ItemData(pick(products, 0), "Tiêu chuẩn", 2), new ItemData(pick(products, 1), "Tiêu chuẩn", 1)));

        saveOrder("FC1002", "Phạm Quốc Bảo", "0905333444", "Trần Gia Hân", "0914222888",
                "45 Lê Duẩn, Hải Châu, Đà Nẵng", "COMPLETED", "PAID", "VIETQR",
                now.minusDays(10), now.minusDays(10).plusHours(3), customer,
                List.of(new ItemData(pick(products, 2), "VIP", 1)));

        saveOrder("FC1003", "Đặng Minh Khoa", "0935777999", "Võ Thanh Trúc", "0905888111",
                "88 Võ Nguyên Giáp, Sơn Trà, Đà Nẵng", "COMPLETED", "PAID", "VIETQR",
                now.minusDays(6), now.minusDays(6).plusHours(2), customer,
                List.of(new ItemData(pick(products, 0), "Lớn", 1), new ItemData(pick(products, 3), "Tiêu chuẩn", 2)));

        saveOrder("FC1004", "Hoàng Anh Tuấn", "0913444555", "Ngô Phương Thảo", "0988123456",
                "210 Điện Biên Phủ, Thanh Khê, Đà Nẵng", "COMPLETED", "PAID", "COD",
                now.minusDays(2), now.minusDays(2).plusHours(2), customer,
                List.of(new ItemData(pick(products, 1), "Tiêu chuẩn", 2), new ItemData(pick(products, 4), "Tiêu chuẩn", 1)));

        // 2. Đơn COMPLETED HÔM NAY (hiển thị trên thẻ Doanh thu hôm nay)
        saveOrder("FC1005", "Lê Thảo Vy", "0905888999", "Đỗ Hải Đăng", "0977654321",
                "32 Phan Châu Trinh, Hải Châu, Đà Nẵng", "COMPLETED", "PAID", "VIETQR",
                now.minusHours(3), now.minusHours(1), customer,
                List.of(new ItemData(pick(products, 0), "Tiêu chuẩn", 2)));

        saveOrder("FC1006", "Trần Minh Quân", "0905666777", "Lý Bảo Ngọc", "0905999888",
                "15 Bạch Đằng, Hải Châu, Đà Nẵng", "COMPLETED", "PAID", "VIETQR",
                now.minusHours(2), now.minusMinutes(30), customer,
                List.of(new ItemData(pick(products, 2), "Tiêu chuẩn", 1)));

        // 3. Đơn ĐANG XỬ LÝ & SẮP TRỄ / QUÁ GIỜ GIAO (hiển thị cảnh báo đơn sắp trễ)
        saveOrder("FC1007", "Hoàng Mỹ Linh", "0905999222", "Hoàng Mỹ Linh", "0905999222",
                "74 Trần Phú, Hải Châu, Đà Nẵng", "PREPARING", "PAID", "VIETQR",
                now.minusHours(1), now.plusMinutes(40), customer,
                List.of(new ItemData(pick(products, 0), "Tiêu chuẩn", 1), new ItemData(pick(products, 4), "Tiêu chuẩn", 1)));

        saveOrder("FC1008", "Bùi Anh Tuấn", "0913444555", "Phạm Thu Hà", "0912333444",
                "19 Nguyễn Hữu Thọ, Hải Châu, Đà Nẵng", "WAITING_APPROVAL", "PAID", "VIETQR",
                now.minusHours(2), now.minusMinutes(15), customer,
                List.of(new ItemData(pick(products, 1), "Lớn", 2)));

        // 4. Đơn PENDING & UNPAID (hiển thị cảnh báo thanh toán VietQR chưa xác nhận)
        saveOrder("FC1009", "Ngô Phương Thảo", "0988123456", "Ngô Phương Thảo", "0988123456",
                "102 Hùng Vương, Hải Châu, Đà Nẵng", "PENDING", "UNPAID", "VIETQR",
                now.minusMinutes(25), now.plusHours(3), customer,
                List.of(new ItemData(pick(products, 2), "Tiêu chuẩn", 1)));

        // 5. Đơn CANCELLED (kiểm tra biểu đồ trạng thái & không tính vào doanh thu)
        saveOrder("FC1010", "Khách Hủy Đơn", "0901000111", "Khách Hủy Đơn", "0901000111",
                "56 Hàm Nghi, Thanh Khê, Đà Nẵng", "CANCELLED", "UNPAID", "COD",
                now.minusDays(1), now.minusDays(1).plusHours(2), customer,
                List.of(new ItemData(pick(products, 3), "Tiêu chuẩn", 2)));

        log.info("[DataSeeder] Đã nạp thành công 10 đơn hàng mẫu chuẩn schema flower_shop_db.");
    }

    private Product pick(List<Product> list, int idx) {
        return list.get(Math.floorMod(idx, list.size()));
    }

    private void saveOrder(
            String orderCode,
            String senderName,
            String senderPhone,
            String receiverName,
            String receiverPhone,
            String shippingAddress,
            String statusStr,
            String paymentStatusStr,
            String paymentMethodStr,
            LocalDateTime createdAt,
            LocalDateTime deliveryTime,
            User user,
            List<ItemData> itemList
    ) {
        Order order = new Order();
        setField(order, orderCode, "orderCode");
        setField(order, user, "user");
        setField(order, senderName, "senderName");
        setField(order, senderPhone, "senderPhone");
        setField(order, receiverName, "receiverName");
        setField(order, receiverPhone, "receiverPhone");
        setField(order, shippingAddress, "shippingAddress");
        setField(order, BigDecimal.ZERO, "shippingFee");
        setField(order, deliveryTime, "deliveryTime");
        setField(order, false, "isAnonymous");
        setField(order, "Chúc mừng ngày đặc biệt thật rạng rỡ và hạnh phúc!", "cardMessage");
        setField(order, "", "bannerMessage");
        setField(order, true, "requirePhotoPreview");
        setField(order, createdAt, "createdAt");

        setEnumField(order, paymentMethodStr, "paymentMethod");
        setEnumField(order, paymentStatusStr, "paymentStatus");
        setEnumField(order, statusStr, "status");

        BigDecimal totalAmount = BigDecimal.ZERO;
        List<OrderItem> orderItems = new ArrayList<>();

        for (ItemData item : itemList) {
            Product p = item.product();
            BigDecimal unitPrice = p.getSalePrice() != null ? p.getSalePrice() : p.getPrice();
            totalAmount = totalAmount.add(unitPrice.multiply(BigDecimal.valueOf(item.quantity())));

            OrderItem oi = new OrderItem();
            setField(oi, order, "order");
            setField(oi, p, "product");
            setField(oi, item.variantName(), "variantName");
            setField(oi, item.quantity(), "quantity");
            setField(oi, unitPrice, "priceAtPurchase");
            orderItems.add(oi);
        }

        BigDecimal discountAmount = BigDecimal.ZERO;
        BigDecimal finalAmount = totalAmount.subtract(discountAmount);

        setField(order, totalAmount, "totalAmount");
        setField(order, discountAmount, "discountAmount");
        setField(order, finalAmount, "finalAmount");
        setField(order, orderItems, "items", "orderItems");

        Order savedOrder = orderRepository.save(order);
        entityManager.flush();

        // Đảm bảo lưu order_items kể cả khi entity Order không bật CascadeType.ALL
        for (OrderItem oi : orderItems) {
            if (readId(oi) == null) {
                setField(oi, savedOrder, "order");
                entityManager.persist(oi);
            }
        }
    }

    private record ItemData(Product product, String variantName, int quantity) {}

    private Object readId(Object target) {
        try {
            Field f = target.getClass().getDeclaredField("id");
            f.setAccessible(true);
            return f.get(target);
        } catch (Exception e) {
            return null;
        }
    }

    private void setField(Object target, Object value, String... fieldNames) {
        if (target == null || value == null) return;
        for (String name : fieldNames) {
            Class<?> current = target.getClass();
            while (current != null && current != Object.class) {
                try {
                    Field f = current.getDeclaredField(name);
                    f.setAccessible(true);
                    f.set(target, value);
                } catch (Exception ignored) {
                }
                current = current.getSuperclass();
            }
        }
    }

    private void setEnumField(Object target, String enumValue, String fieldName) {
        Class<?> current = target.getClass();
        while (current != null && current != Object.class) {
            try {
                Field f = current.getDeclaredField(fieldName);
                f.setAccessible(true);
                Class<?> type = f.getType();
                if (type.isEnum()) {
                    for (Object c : type.getEnumConstants()) {
                        if (c.toString().equalsIgnoreCase(enumValue)) {
                            f.set(target, c);
                            return;
                        }
                    }
                } else if (type == String.class) {
                    f.set(target, enumValue);
                    return;
                }
            } catch (Exception ignored) {
            }
            current = current.getSuperclass();
        }
    }
}