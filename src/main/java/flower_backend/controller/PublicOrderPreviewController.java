package flower_backend.controller;

import flower_backend.dto.FloristWorkflowDtos.*;
import flower_backend.service.FloristWorkflowService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/order-preview")
@RequiredArgsConstructor
public class PublicOrderPreviewController {

    private final FloristWorkflowService workflowService;

    @GetMapping("/{token}")
    public ResponseEntity<PublicOrderPreviewDto> getPreview(@PathVariable String token) {
        return ResponseEntity.ok(workflowService.getPublicPreview(token));
    }

    @PostMapping("/{token}/review")
    public ResponseEntity<PublicOrderPreviewDto> submitReview(
            @PathVariable String token,
            @RequestBody CustomerReviewRequest request
    ) {
        return ResponseEntity.ok(workflowService.submitCustomerReview(token, request));
    }
}