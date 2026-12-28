package flower_backend.repository;

import flower_backend.entity.UserActivityLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface UserActivityLogRepository extends JpaRepository<UserActivityLog, Long> {
    List<UserActivityLog> findTop100ByOrderByCreatedAtDescIdDesc();
}