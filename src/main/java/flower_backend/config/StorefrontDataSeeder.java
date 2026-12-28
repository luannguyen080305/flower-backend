package flower_backend.config;

import flower_backend.entity.Category;
import flower_backend.entity.Product;
import flower_backend.repository.CategoryRepository;
import flower_backend.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
public class StorefrontDataSeeder implements ApplicationRunner {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (categoryRepository.count() == 0) {
                List<String[]> defaultCategories = List.of(
                        new String[]{"Sinh nhật", "sinh-nhat"},
                        new String[]{"Khai trương", "khai-truong"},
                        new String[]{"Kỷ niệm", "ky-niem"},
                        new String[]{"Tang lễ", "tang-le"},
                        new String[]{"Tỏ tình", "to-tinh"},
                        new String[]{"Lễ Tết", "le-tet"},
                        new String[]{"Khác", "khac"}
                );
                for (String[] item : defaultCategories) {
                    Category c = new Category();
                    invokeSetter(c, "setName", String.class, item[0]);
                    invokeSetter(c, "setSlug", String.class, item[1]);
                    invokeSetter(c, "setDescription", String.class, "Bộ sưu tập hoa tươi dịp " + item[0]);
                    invokeSetter(c, "setIsActive", Boolean.class, true);
                    categoryRepository.save(c);
                }
            }

            if (productRepository.count() == 0) {
                Category defaultCat = categoryRepository.findAll().stream().findFirst().orElse(null);

                createSampleProduct(
                        "Bó hồng ngọt ngào", "DF-HKD-001", "bo-hong-ngot-ngao",
                        new BigDecimal("499000"), new BigDecimal("399000"), new BigDecimal("210000"),
                        "https://images.unsplash.com/photo-1561181286-d3fee7d55364?auto=format&fit=crop&w=800&q=85",
                        "Bó hoa hồng kem dâu pastel gói giấy lụa hồng phấn dịu dàng.",
                        true, false, defaultCat
                );

                createSampleProduct(
                        "Bó hướng dương rực rỡ", "DF-HDR-002", "bo-huong-duong-ruc-ro",
                        new BigDecimal("349000"), null, new BigDecimal("160000"),
                        "https://images.unsplash.com/photo-1597848212624-a19eb35e2651?auto=format&fit=crop&w=800&q=85",
                        "Những đóa hướng dương vàng tươi tràn đầy năng lượng.",
                        false, true, defaultCat
                );

                createSampleProduct(
                        "Bó cẩm tú cầu thanh mát", "DF-CTC-003", "bo-cam-tu-cau-thanh-mat",
                        new BigDecimal("450000"), null, new BigDecimal("220000"),
                        "https://images.unsplash.com/photo-1526047932273-341f2a7631f9?auto=format&fit=crop&w=800&q=85",
                        "Cẩm tú cầu xanh dương phối cùng lá bạc trang nhã.",
                        false, false, defaultCat
                );

                createSampleProduct(
                        "Bó hồng đỏ quyến rũ", "DF-HDQ-004", "bo-hong-do-quyen-ru",
                        new BigDecimal("599000"), new BigDecimal("499000"), new BigDecimal("260000"),
                        "https://images.unsplash.com/photo-1518709268805-4e9042af9f23?auto=format&fit=crop&w=800&q=85",
                        "Hoa hồng đỏ nhung tuyển chọn biểu tượng cho tình yêu nồng nàn.",
                        false, false, defaultCat
                );
            }
        } catch (Exception e) {
            System.err.println("StorefrontDataSeeder notice: " + e.getMessage());
        }
    }

    private void createSampleProduct(
            String name, String sku, String slug, BigDecimal price, BigDecimal salePrice, BigDecimal costPrice,
            String imageUrl, String description, boolean bestSeller, boolean isNew, Category category
    ) {
        Product p = new Product();
        invokeSetter(p, "setName", String.class, name);
        invokeSetter(p, "setSku", String.class, sku);
        invokeSetter(p, "setCode", String.class, sku);
        invokeSetter(p, "setSlug", String.class, slug);
        invokeSetter(p, "setPrice", BigDecimal.class, price);
        invokeSetter(p, "setSellingPrice", BigDecimal.class, price);
        invokeSetter(p, "setCostPrice", BigDecimal.class, costPrice);
        if (salePrice != null) {
            invokeSetter(p, "setSalePrice", BigDecimal.class, salePrice);
            invokeSetter(p, "setDiscountPrice", BigDecimal.class, salePrice);
        }
        invokeSetter(p, "setImageUrl", String.class, imageUrl);
        invokeSetter(p, "setThumbnailUrl", String.class, imageUrl);
        invokeSetter(p, "setDescription", String.class, description);
        invokeSetter(p, "setStockQuantity", Integer.class, 25);
        invokeSetter(p, "setStock", Integer.class, 25);
        invokeSetter(p, "setIsBestSeller", Boolean.class, bestSeller);
        invokeSetter(p, "setIsNew", Boolean.class, isNew);
        invokeSetter(p, "setIsNewArrival", Boolean.class, isNew);
        invokeSetter(p, "setIsActive", Boolean.class, true);
        invokeSetter(p, "setCreatedAt", LocalDateTime.class, LocalDateTime.now());
        if (category != null) {
            invokeSetter(p, "setCategory", Category.class, category);
        }
        productRepository.save(p);
    }

    private void invokeSetter(Object target, String methodName, Class<?> paramType, Object value) {
        try {
            Method m = target.getClass().getMethod(methodName, paramType);
            m.invoke(target, value);
        } catch (Exception ignored) {
        }
    }
}