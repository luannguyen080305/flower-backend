package flower_backend.repository;

import flower_backend.entity.OrderPreview;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OrderPreviewRepository extends JpaRepository<OrderPreview, Long> {
    List<OrderPreview> findByOrderIdOrderByVersionNumberDesc(Long orderId);
}