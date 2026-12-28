package flower_backend.dto.discovery;

import lombok.Builder;
import lombok.Data;
import java.util.List;

@Data
@Builder
public class DiscoveryPageResponse {
    private List<DiscoveryProductDTO> items;
    private int page;
    private int size;
    private long totalItems;
    private int totalPages;
}