package az.fitnest.user.controller;

import az.fitnest.user.dto.admin.CustomersSummaryResponse;
import az.fitnest.user.dto.response.AdminUserResponse;
import az.fitnest.user.service.AdminUserService;
import az.fitnest.user.service.dashboard.AdminCustomersSummaryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * Admin panel customers page, under its own /admin/v1 prefix (as the landing site has /landing/v1).
 * Always customers only (ROLE_USER); the team is not listed or counted.
 */
@RestController
@RequestMapping("/admin/v1/customers")
@RequiredArgsConstructor
@Tag(name = "Admin customers", description = "Admin panel: customers list and cards")
public class AdminCustomersController {

    private static final List<String> CUSTOMERS = List.of("ROLE_USER");
    private static final int MAX_PAGE_SIZE = 100;

    private final AdminUserService adminUserService;
    private final AdminCustomersSummaryService summaryService;

    @Operation(summary = "Customers list: search, package, duration, subscription status, registration dates, sort")
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public ResponseEntity<az.fitnest.user.dto.PaginatedResponse<AdminUserResponse>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long packageId,
            @RequestParam(required = false) Integer packageDuration,
            @RequestParam(required = false) String subscriptionStatus,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) LocalDate registrationFrom,
            @RequestParam(required = false) LocalDate registrationTo) {
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.clamp(size, 1, MAX_PAGE_SIZE));
        return ResponseEntity.ok(adminUserService.getAllUsers(pageable, packageId, packageDuration,
                blankToNull(subscriptionStatus), blankToNull(sort), search, CUSTOMERS, registrationFrom, registrationTo));
    }

    @Operation(summary = "Customers cards: today's counts and 30-day trend lines")
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/summary")
    public ResponseEntity<CustomersSummaryResponse> summary() {
        return ResponseEntity.ok(summaryService.getSummary());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
