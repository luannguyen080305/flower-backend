package flower_backend.repository;

import flower_backend.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {
    Optional<Order> findByOrderCode(String orderCode);
    List<Order> findAllByOrderByDeliveryTimeAsc();
    List<Order> findByStatusOrderByDeliveryTimeAsc(Order.OrderStatus status);
}