package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "wish_templates")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class WishTemplate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occasion_name", nullable = false, length = 100)
    private String occasionName;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;
}