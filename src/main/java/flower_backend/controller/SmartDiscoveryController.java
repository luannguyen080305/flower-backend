package flower_backend.controller;

import flower_backend.dto.discovery.*;
import flower_backend.service.SmartDiscoveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/storefront/discovery")
@RequiredArgsConstructor
public class SmartDiscoveryController {

    private final SmartDiscoveryService discoveryService;

    @GetMapping("/filters")
    public ResponseEntity<DiscoveryFiltersResponse> getFilters() {
        return ResponseEntity.ok(discoveryService.getDiscoveryMetadata());
    }

    @GetMapping("/instant-search")
    public ResponseEntity<List<InstantSearchItemDTO>> instantSearch(
            @RequestParam(value = "q", required = false) String q
    ) {
        return ResponseEntity.ok(discoveryService.instantSearch(q));
    }

    @GetMapping("/products")
    public ResponseEntity<DiscoveryPageResponse> discoverProducts(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "occasion", required = false) String occasion,
            @RequestParam(value = "style", required = false) String style,
            @RequestParam(value = "flower", required = false) String flower,
            @RequestParam(value = "color", required = false) String color,
            @RequestParam(value = "minPrice", required = false) BigDecimal minPrice,
            @RequestParam(value = "maxPrice", required = false) BigDecimal maxPrice,
            @RequestParam(value = "inStock", required = false) Boolean inStock,
            @RequestParam(value = "promo", required = false) Boolean promo,
            @RequestParam(value = "express", required = false) Boolean express,
            @RequestParam(value = "sort", defaultValue = "popular") String sort,
            @RequestParam(value = "page", defaultValue = "0") Integer page,
            @RequestParam(value = "size", defaultValue = "12") Integer size
    ) {
        return ResponseEntity.ok(discoveryService.discoverProducts(
                q, occasion, style, flower, color, minPrice, maxPrice,
                inStock, promo, express, sort, page, size
        ));
    }
}