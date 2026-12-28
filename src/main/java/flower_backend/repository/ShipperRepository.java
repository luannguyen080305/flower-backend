package flower_backend.repository;

import flower_backend.entity.Shipper;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ShipperRepository extends JpaRepository<Shipper, Long> {
    List<Shipper> findAllByOrderByIdAsc();
    Optional<Shipper> findByPhone(String phone);
}