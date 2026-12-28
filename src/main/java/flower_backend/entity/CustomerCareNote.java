package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "customer_care_notes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CustomerCareNote {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = true)
    private User user;

    @Column(name = "customer_phone", length = 30)
    private String customerPhone;

    @Builder.Default
    @Column(nullable = false, length = 60)
    private String tag = "Chăm sóc chung";

    @Column(name = "note_content", nullable = false, length = 1000)
    private String noteContent;

    @Column(name = "created_by_name", length = 120)
    private String createdByName;

    @Builder.Default
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}