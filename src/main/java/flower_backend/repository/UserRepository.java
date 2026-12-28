package flower_backend.repository;

import flower_backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByPhone(String phone);
    Optional<User> findByEmail(String email);
    Optional<User> findByPhoneOrEmail(String phone, String email);
    boolean existsByPhone(String phone);
    boolean existsByEmail(String email);
    List<User> findAllByOrderByIdDesc();
    List<User> findByRoleInOrderByIdDesc(Collection<User.Role> roles);
    long countByRoleAndIsActiveTrue(User.Role role);
}