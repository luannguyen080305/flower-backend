package flower_backend.controller;

import flower_backend.dto.AccountProfileDtos.*;
import flower_backend.service.AccountProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/account/profile")
@RequiredArgsConstructor
public class AccountProfileController {

    private final AccountProfileService accountProfileService;

    public record ErrorResponse(String message) {}

    @GetMapping
    public AccountDashboardDto getDashboard() {
        return accountProfileService.getDashboard();
    }

    @PutMapping
    public AccountActionResponse updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        return accountProfileService.updateProfile(request);
    }

    @PutMapping("/password")
    public AccountActionResponse changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        return accountProfileService.changePassword(request);
    }

    @GetMapping("/addresses")
    public List<AddressDto> getMyAddresses() {
        return accountProfileService.getMyAddresses();
    }

    @PostMapping("/addresses")
    public ResponseEntity<AddressDto> createAddress(@Valid @RequestBody AddressUpsertRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(accountProfileService.createAddress(request));
    }

    @PutMapping("/addresses/{id}")
    public AddressDto updateAddress(@PathVariable Long id,
                                    @Valid @RequestBody AddressUpsertRequest request) {
        return accountProfileService.updateAddress(id, request);
    }

    @PatchMapping("/addresses/{id}/default")
    public AddressDto setDefaultAddress(@PathVariable Long id) {
        return accountProfileService.setDefaultAddress(id);
    }

    @DeleteMapping("/addresses/{id}")
    public AccountActionResponse deleteAddress(@PathVariable Long id) {
        return accountProfileService.deleteAddress(id);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleStatusException(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : "Yêu cầu không hợp lệ.";
        return ResponseEntity.status(ex.getStatusCode()).body(new ErrorResponse(message));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException ex) {
        FieldError firstError = ex.getBindingResult().getFieldErrors().stream().findFirst().orElse(null);
        String message = firstError != null && firstError.getDefaultMessage() != null
                ? firstError.getDefaultMessage()
                : "Dữ liệu gửi lên chưa hợp lệ.";
        return ResponseEntity.badRequest().body(new ErrorResponse(message));
    }
}