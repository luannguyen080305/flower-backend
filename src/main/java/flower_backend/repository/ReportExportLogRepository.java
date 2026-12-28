package flower_backend.repository;

import flower_backend.entity.ReportExportLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ReportExportLogRepository extends JpaRepository<ReportExportLog, Long> {
    List<ReportExportLog> findTop30ByOrderByCreatedAtDescIdDesc();
}