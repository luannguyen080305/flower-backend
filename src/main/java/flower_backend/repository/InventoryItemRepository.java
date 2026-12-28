package flower_backend.repository;

import flower_backend.entity.InventoryItem;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface InventoryItemRepository extends JpaRepository<InventoryItem, Long> {
    List<InventoryItem> findByIsActiveTrueOrderByNameAsc();
    boolean existsBySkuIgnoreCase(String sku);
}