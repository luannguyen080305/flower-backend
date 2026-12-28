package flower_backend.repository;

import flower_backend.entity.MembershipTierConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MembershipTierConfigRepository extends JpaRepository<MembershipTierConfig, Long> {
    List<MembershipTierConfig> findAllByOrderByTierOrderAsc();
    Optional<MembershipTierConfig> findByTierCodeIgnoreCase(String tierCode);
}