package flower_backend.repository;

import flower_backend.entity.InventoryTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface InventoryTransactionRepository extends JpaRepository<InventoryTransaction, Long> {
    List<InventoryTransaction> findTop150ByOrderByCreatedAtDescIdDesc();
    List<InventoryTransaction> findByItemIdOrderByCreatedAtDescIdDesc(Long itemId);
}