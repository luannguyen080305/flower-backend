package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "report_material_expenses")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ReportMaterialExpense {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "expense_date", nullable = false)
    private LocalDate expenseDate;

    @Builder.Default
    @Column(name = "category_name", nullable = false, length = 100)
    private String categoryName = "Hoa tươi & Lá phụ";

    @Column(nullable = false, length = 300)
    private String description;

    @Builder.Default
    @Column(nullable = false, precision = 15, scale = 0)
    private BigDecimal amount = BigDecimal.ZERO;

    @Column(name = "created_by", length = 120)
    private String createdBy;

    @Builder.Default
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}