package flower_backend.controller;

import flower_backend.dto.FloristWorkflowDtos.*;
import flower_backend.service.FloristWorkflowService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/admin/florist-workflow")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'FLORIST')")
public class FloristWorkflowController {

    private final FloristWorkflowService workflowService;

    @GetMapping("/tasks")
    public ResponseEntity<List<FloristTaskDto>> getTasks(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long floristId
    ) {
        return ResponseEntity.ok(workflowService.getWorkshopTasks(status, floristId));
    }

    @GetMapping("/staff")
    public ResponseEntity<List<FloristStaffDto>> getStaff() {
        return ResponseEntity.ok(workflowService.getFloristStaffList());
    }

    @PatchMapping("/{orderId}/assign")
    public ResponseEntity<FloristTaskDto> assignFlorist(
            @PathVariable Long orderId,
            @RequestBody AssignFloristRequest request
    ) {
        return ResponseEntity.ok(workflowService.assignFlorist(orderId, request.getFloristId()));
    }

    @PatchMapping("/{orderId}/start")
    public ResponseEntity<FloristTaskDto> startPreparing(@PathVariable Long orderId) {
        return ResponseEntity.ok(workflowService.startPreparing(orderId));
    }

    @PostMapping(value = "/{orderId}/upload-preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FloristTaskDto> uploadPreview(
            @PathVariable Long orderId,
            @RequestPart("file") MultipartFile file
    ) {
        return ResponseEntity.ok(workflowService.uploadFinishedPhoto(orderId, file));
    }
}