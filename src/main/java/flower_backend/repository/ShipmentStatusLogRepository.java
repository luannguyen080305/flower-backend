package flower_backend.repository;

import flower_backend.entity.ShipmentStatusLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ShipmentStatusLogRepository extends JpaRepository<ShipmentStatusLog, Long> {
    List<ShipmentStatusLog> findByShipmentIdOrderByCreatedAtDescIdDesc(Long shipmentId);
}