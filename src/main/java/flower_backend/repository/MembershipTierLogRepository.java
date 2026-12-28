package flower_backend.repository;

import flower_backend.entity.MembershipTierLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MembershipTierLogRepository extends JpaRepository<MembershipTierLog, Long> {
    List<MembershipTierLog> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);
}