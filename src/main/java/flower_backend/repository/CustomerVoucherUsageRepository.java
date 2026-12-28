package flower_backend.repository;

import flower_backend.entity.CustomerVoucherUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CustomerVoucherUsageRepository extends JpaRepository<CustomerVoucherUsage, Long> {
    List<CustomerVoucherUsage> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);
}