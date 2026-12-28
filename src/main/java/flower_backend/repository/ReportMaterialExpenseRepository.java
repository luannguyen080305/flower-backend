package flower_backend.repository;

import flower_backend.entity.ReportMaterialExpense;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;

public interface ReportMaterialExpenseRepository extends JpaRepository<ReportMaterialExpense, Long> {
    List<ReportMaterialExpense> findByExpenseDateBetweenOrderByExpenseDateDescIdDesc(LocalDate start, LocalDate end);
}