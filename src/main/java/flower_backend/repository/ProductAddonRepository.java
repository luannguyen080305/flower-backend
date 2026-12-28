package flower_backend.repository;

import flower_backend.entity.ProductAddon;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ProductAddonRepository extends JpaRepository<ProductAddon, Long> {
    List<ProductAddon> findByIsActiveTrueOrderByIdAsc();
}