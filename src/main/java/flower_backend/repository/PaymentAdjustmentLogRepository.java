package flower_backend.repository;

import flower_backend.entity.PaymentAdjustmentLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PaymentAdjustmentLogRepository extends JpaRepository<PaymentAdjustmentLog, Long> {
    List<PaymentAdjustmentLog> findByTransactionIdOrderByCreatedAtDescIdDesc(Long transactionId);
}