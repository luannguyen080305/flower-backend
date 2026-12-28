package flower_backend.repository;

import flower_backend.entity.UserLoginLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface UserLoginLogRepository extends JpaRepository<UserLoginLog, Long> {
    List<UserLoginLog> findTop100ByOrderByLoginAtDescIdDesc();
}