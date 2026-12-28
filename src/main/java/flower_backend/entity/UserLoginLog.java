package flower_backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "user_login_logs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class UserLoginLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false, length = 150)
    private String email;

    @Column(name = "full_name", length = 120)
    private String fullName;

    @Column(name = "role_name", length = 30)
    private String roleName;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    private LoginStatus status = LoginStatus.SUCCESS;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "user_agent", length = 300)
    private String userAgent;

    @Column(length = 255)
    private String note;

    @Builder.Default
    @Column(name = "login_at", updatable = false)
    private LocalDateTime loginAt = LocalDateTime.now();

    public enum LoginStatus {
        SUCCESS,
        FAILED,
        LOCKED_BLOCKED
    }
}