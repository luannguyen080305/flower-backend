package flower_backend.repository;

import flower_backend.entity.FlashSale;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface FlashSaleRepository extends JpaRepository<FlashSale, Long> {
    List<FlashSale> findAllByOrderByIdDesc();
}