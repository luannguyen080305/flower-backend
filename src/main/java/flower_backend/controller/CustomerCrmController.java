package flower_backend.controller;

import flower_backend.dto.CustomerCrmDtos.*;
import flower_backend.service.CustomerCrmService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/customers")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class CustomerCrmController {

    private final CustomerCrmService crmService;

    @GetMapping
    public ResponseEntity<List<CustomerSummaryDto>> getCustomers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String tier,
            @RequestParam(required = false) String accountType
    ) {
        return ResponseEntity.ok(crmService.getCustomers(keyword, tier, accountType));
    }

    @GetMapping("/profile/{customerKey}")
    public ResponseEntity<CustomerDetailDto> getCustomerDetail(@PathVariable String customerKey) {
        return ResponseEntity.ok(crmService.getCustomerDetailByKey(customerKey));
    }

    @PutMapping("/{id}")
    public ResponseEntity<CustomerSummaryDto> updateProfile(
            @PathVariable Long id,
            @RequestBody UpdateCustomerRequest request
    ) {
        return ResponseEntity.ok(crmService.updateCustomerProfile(id, request));
    }

    @PostMapping("/profile/{customerKey}/care-notes")
    public ResponseEntity<CareNoteDto> addCareNote(
            @PathVariable String customerKey,
            @RequestBody AddCareNoteRequest request
    ) {
        return ResponseEntity.ok(crmService.addCareNoteByKey(customerKey, request));
    }

    @PostMapping("/guests/{phoneKey}/convert")
    public ResponseEntity<CustomerDetailDto> convertGuestToMember(
            @PathVariable String phoneKey,
            @RequestBody ConvertGuestRequest request
    ) {
        return ResponseEntity.ok(crmService.convertGuestToMember(phoneKey, request));
    }

    @PostMapping("/sync-tiers")
    public ResponseEntity<?> syncAllTiers() {
        return ResponseEntity.ok(crmService.syncAndAutoUpgradeAllCustomers());
    }

    @PostMapping("/{id}/adjust-tier")
    public ResponseEntity<TierLogDto> adjustTier(
            @PathVariable Long id,
            @RequestBody ManualTierChangeRequest request
    ) {
        return ResponseEntity.ok(crmService.adjustTierManually(id, request));
    }

    @PostMapping("/{id}/issue-perk-voucher")
    public ResponseEntity<VoucherUsageDto> issueNextOrderVoucher(@PathVariable Long id) {
        return ResponseEntity.ok(crmService.issueNextOrderPerkVoucher(id));
    }

    @GetMapping("/tier-configs")
    public ResponseEntity<List<TierConfigDto>> getTierConfigs() {
        return ResponseEntity.ok(crmService.getTierConfigs());
    }

    @PutMapping("/tier-configs/{id}")
    public ResponseEntity<TierConfigDto> updateTierConfig(
            @PathVariable Long id,
            @RequestBody TierConfigDto request
    ) {
        return ResponseEntity.ok(crmService.updateTierConfig(id, request));
    }
}