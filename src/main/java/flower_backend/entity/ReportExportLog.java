package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "report_export_logs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ReportExportLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "report_type", nullable = false, length = 50)
    private String reportType;

    @Enumerated(EnumType.STRING)
    @Column(name = "export_format", nullable = false, length = 20)
    private ExportFormat exportFormat;

    @Column(name = "date_range", nullable = false, length = 100)
    private String dateRange;

    @Column(name = "performed_by", nullable = false, length = 120)
    private String performedBy;

    @Builder.Default
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public enum ExportFormat {
        VIEW,
        EXCEL,
        PDF
    }
}