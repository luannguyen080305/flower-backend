package flower_backend.controller;

import flower_backend.dto.ReportDtos.*;
import flower_backend.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/admin/reports")
@PreAuthorize("hasRole('ADMIN')") // Chỉ quản trị viên có quyền mới được xem & xuất báo cáo tài chính
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    @GetMapping("/summary")
    public ResponseEntity<ComprehensiveReportResponse> getComprehensiveReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "DAILY") String groupBy
    ) {
        return ResponseEntity.ok(reportService.buildReport(startDate, endDate, groupBy));
    }

    @PostMapping("/expenses")
    public ResponseEntity<MaterialExpenseDto> addMaterialExpense(@RequestBody CreateMaterialExpenseRequest request) {
        return ResponseEntity.ok(reportService.addMaterialExpense(request));
    }

    @DeleteMapping("/expenses/{id}")
    public ResponseEntity<Void> deleteMaterialExpense(@PathVariable Long id) {
        reportService.deleteMaterialExpense(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/export/excel")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "DAILY") String groupBy
    ) {
        byte[] bytes = reportService.exportExcelReport(startDate, endDate, groupBy);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=bao-cao-tai-chinh-do-florist.xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @GetMapping("/export/pdf")
    public ResponseEntity<byte[]> exportPdf(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "DAILY") String groupBy
    ) {
        byte[] bytes = reportService.exportPdfReport(startDate, endDate, groupBy);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=bao-cao-tai-chinh-do-florist.pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(bytes);
    }
}