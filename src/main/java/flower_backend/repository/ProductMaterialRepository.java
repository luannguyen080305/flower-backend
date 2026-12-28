package flower_backend.repository;

import flower_backend.entity.ProductMaterial;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ProductMaterialRepository extends JpaRepository<ProductMaterial, Long> {
    List<ProductMaterial> findByProductIdOrderByIdAsc(Long productId);
    Optional<ProductMaterial> findByProductIdAndItemId(Long productId, Long itemId);
    void deleteByProductIdAndItemId(Long productId, Long itemId);
}