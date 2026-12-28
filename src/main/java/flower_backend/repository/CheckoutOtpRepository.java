package flower_backend.repository;

import flower_backend.entity.CheckoutOtpVerification;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.Optional;

public interface CheckoutOtpRepository extends JpaRepository<CheckoutOtpVerification, Long> {
    long countByPhoneAndCreatedAtAfter(String phone, LocalDateTime after);
    long countByIpAddressAndCreatedAtAfter(String ipAddress, LocalDateTime after);
    Optional<CheckoutOtpVerification> findTopByPhoneOrderByCreatedAtDesc(String phone);

    // Khóa dòng khi tiêu thụ token OTP để tránh dùng lại do gửi 2 request cùng lúc
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM CheckoutOtpVerification o WHERE o.verificationToken = :token AND o.phone = :phone")
    Optional<CheckoutOtpVerification> findForConsume(@Param("token") String token, @Param("phone") String phone);
}