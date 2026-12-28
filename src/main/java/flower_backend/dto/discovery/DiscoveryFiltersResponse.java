package flower_backend.dto.discovery;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DiscoveryFiltersResponse {
    private List<OccasionOption> occasions;
    private List<String> styles;
    private List<String> flowerTypes;
    private List<ColorToneOption> colorTones;

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class OccasionOption {
        private Long id;
        private String name;
        private String slug;
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ColorToneOption {
        private String name;
        private String hex;
    }
}