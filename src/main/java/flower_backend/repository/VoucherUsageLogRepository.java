package flower_backend.repository;

import flower_backend.entity.VoucherUsageLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface VoucherUsageLogRepository extends JpaRepository<VoucherUsageLog, Long> {
    List<VoucherUsageLog> findAllByOrderByUsedAtDescIdDesc();
    List<VoucherUsageLog> findByVoucherIdOrderByUsedAtDescIdDesc(Long voucherId);
}