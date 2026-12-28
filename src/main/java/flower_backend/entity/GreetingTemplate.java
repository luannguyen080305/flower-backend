package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "greeting_templates")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GreetingTemplate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 80)
    private String occasion;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(nullable = false, length = 500)
    private String content;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;
}