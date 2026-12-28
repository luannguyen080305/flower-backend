// StorefrontBannerRepository.java
package flower_backend.repository;

import flower_backend.entity.StorefrontBanner;
import flower_backend.entity.StorefrontBanner.ApprovalStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface StorefrontBannerRepository extends JpaRepository<StorefrontBanner, Long> {
    List<StorefrontBanner> findByApprovalStatusAndIsActiveTrueOrderByDisplayOrderAscIdDesc(ApprovalStatus status);
    List<StorefrontBanner> findAllByOrderByDisplayOrderAscIdDesc();
}