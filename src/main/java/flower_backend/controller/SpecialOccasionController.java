package flower_backend.controller;

import flower_backend.dto.SpecialOccasionDtos.*;
import flower_backend.service.SpecialOccasionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class SpecialOccasionController {

    private final SpecialOccasionService occasionService;

    @GetMapping("/api/account/occasions")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OccasionDashboardDto> getDashboard() {
        return ResponseEntity.ok(occasionService.getDashboard());
    }

    @PostMapping("/api/account/occasions")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OccasionItemDto> createOccasion(@Valid @RequestBody OccasionUpsertRequest request) {
        return ResponseEntity.ok(occasionService.createOccasion(request));
    }

    @PutMapping("/api/account/occasions/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OccasionItemDto> updateOccasion(
            @PathVariable Long id,
            @Valid @RequestBody OccasionUpsertRequest request
    ) {
        return ResponseEntity.ok(occasionService.updateOccasion(id, request));
    }

    @PatchMapping("/api/account/occasions/{id}/toggle-notify")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OccasionItemDto> toggleNotify(@PathVariable Long id) {
        return ResponseEntity.ok(occasionService.toggleOccasionNotify(id));
    }

    @DeleteMapping("/api/account/occasions/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ActionMessageDto> deleteOccasion(@PathVariable Long id) {
        return ResponseEntity.ok(occasionService.deleteOccasion(id));
    }

    @PostMapping("/api/account/occasions/{id}/test-reminder")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ActionMessageDto> sendTestReminder(@PathVariable Long id) {
        return ResponseEntity.ok(occasionService.sendTestReminder(id));
    }

    @PatchMapping("/api/account/occasions/preferences")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<OccasionPreferenceDto> updatePreferences(
            @Valid @RequestBody PreferenceUpdateRequest request
    ) {
        return ResponseEntity.ok(occasionService.updatePreferences(request));
    }

    @DeleteMapping("/api/account/occasions/all-data")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ActionMessageDto> deleteAllData(@Valid @RequestBody DeleteAllDataRequest request) {
        return ResponseEntity.ok(occasionService.deleteAllMyOccasionData(request));
    }

    // Endpoint công khai dùng cho liên kết hủy nhận thông báo trong email (POST để tránh bot quét email tự click)
    @PostMapping("/api/storefront/occasions/unsubscribe")
    public ResponseEntity<ActionMessageDto> unsubscribe(@Valid @RequestBody UnsubscribeRequest request) {
        return ResponseEntity.ok(occasionService.unsubscribeByToken(request.getToken()));
    }
}