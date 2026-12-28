package flower_backend.repository;

import flower_backend.entity.PaymentTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {
    Optional<PaymentTransaction> findByTransactionCode(String transactionCode);
    Optional<PaymentTransaction> findFirstByOrderCodeOrderByIdDesc(String orderCode);
    List<PaymentTransaction> findAllByOrderByCreatedAtDescIdDesc();
}