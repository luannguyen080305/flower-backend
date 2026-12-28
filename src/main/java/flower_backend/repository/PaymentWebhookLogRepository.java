package flower_backend.repository;

import flower_backend.entity.PaymentWebhookLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PaymentWebhookLogRepository extends JpaRepository<PaymentWebhookLog, Long> {
    List<PaymentWebhookLog> findTop100ByOrderByReceivedAtDescIdDesc();
    List<PaymentWebhookLog> findByExtractedOrderCodeOrderByReceivedAtDescIdDesc(String orderCode);
}