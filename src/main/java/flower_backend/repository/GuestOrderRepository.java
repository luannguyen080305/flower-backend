package flower_backend.repository;

import flower_backend.entity.GuestOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface GuestOrderRepository extends JpaRepository<GuestOrder, Long> {
    Optional<GuestOrder> findByOrderCodeAndBuyerPhone(String orderCode, String buyerPhone);
    boolean existsByOrderCode(String orderCode);
}