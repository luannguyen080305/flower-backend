// StorefrontSettingRepository.java
package flower_backend.repository;

import flower_backend.entity.StorefrontSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StorefrontSettingRepository extends JpaRepository<StorefrontSetting, Long> {
}