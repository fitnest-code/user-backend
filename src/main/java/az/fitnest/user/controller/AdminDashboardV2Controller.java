package az.fitnest.user.controller;

import az.fitnest.user.dto.dashboard.DashboardCustomerPage;
import az.fitnest.user.dto.dashboard.DashboardNewRegistrations;
import az.fitnest.user.dto.dashboard.DashboardPage;
import az.fitnest.user.dto.dashboard.DashboardPaymentRow;
import az.fitnest.user.dto.dashboard.DashboardRefundRow;
import az.fitnest.user.dto.dashboard.DashboardSubscriptionRow;
import az.fitnest.user.dto.dashboard.DashboardSavedViewRequest;
import az.fitnest.user.dto.dashboard.DashboardSavedViewResponse;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse;
import az.fitnest.user.service.dashboard.AdminDashboardV2Service;
import az.fitnest.user.exception.BadRequestException;
import az.fitnest.user.service.dashboard.DashboardCustomerService;
import az.fitnest.user.service.dashboard.DashboardListService;
import az.fitnest.user.service.dashboard.DashboardListService.PaymentFilter;
import az.fitnest.user.service.dashboard.DashboardListService.RefundFilter;
import az.fitnest.user.service.dashboard.DashboardSavedViewService;
import az.fitnest.user.util.UserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

/**
 * Parallel admin dashboard API surface. Leaves {@link DashboardController} kpi-summary /
 * customer-growth unchanged for production safety.
 */
@RestController
@RequestMapping("/api/v1/admin/dashboard")
@RequiredArgsConstructor
@Tag(name = "Admin Dashboard V2", description = "Non-breaking dashboard summary, customers, saved views")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN', 'OWNER')")
public class AdminDashboardV2Controller {

    private final AdminDashboardV2Service adminDashboardV2Service;
    private final DashboardCustomerService dashboardCustomerService;
    private final DashboardListService dashboardListService;
    private final DashboardSavedViewService dashboardSavedViewService;

    @Operation(summary = "Aggregated dashboard summary (income, obligations, subscriptions, top gyms)")
    @GetMapping("/summary")
    public ResponseEntity<DashboardSummaryResponse> summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo) {
        DashboardRange range = DashboardRange.of(dateFrom, dateTo);
        return ResponseEntity.ok(adminDashboardV2Service.getSummary(range.from(), range.to()));
    }

    @Operation(summary = "New customers, with a period of its own (today unless stated otherwise)",
            description = "datePreset: TODAY, YESTERDAY, LAST_7_DAYS, LAST_30_DAYS or CUSTOM with dateFrom and dateTo. "
                    + "Deleted and blocked accounts are not counted.")
    @GetMapping("/new-registrations")
    public DashboardNewRegistrations newRegistrations(
            @RequestParam(defaultValue = "TODAY") DashboardRange.Preset datePreset,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo) {
        DashboardRange range = DashboardRange.of(datePreset, dateFrom, dateTo);
        return dashboardListService.newRegistrations(range.from(), range.to());
    }

    @Operation(summary = "Customers with a valid subscription, and the count per plan",
            description = "sort: purchasedAt_desc (default), purchasedAt_asc, registeredAt_desc, registeredAt_asc. "
                    + "Only status ACTIVE is supported.")
    @GetMapping("/subscriptions")
    public DashboardPage<DashboardSubscriptionRow, DashboardSubscriptionRow.Summary> subscriptions(
            @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(required = false) Long packageId,
            @RequestParam(required = false) List<String> paymentProviders,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (!"ACTIVE".equals(status)) {
            throw new BadRequestException("status must be ACTIVE");
        }
        return dashboardListService.activeSubscriptions(packageId, paymentProviders, q, sort, page, size);
    }

    @Operation(summary = "Successful payments behind the income card",
            description = "Days are Baku days. sort: paidAt_desc (default), paidAt_asc, amount_desc, amount_asc.")
    @GetMapping("/payments")
    public DashboardPage<DashboardPaymentRow, DashboardPaymentRow.Summary> payments(
            @RequestParam(defaultValue = "LAST_30_DAYS") DashboardRange.Preset datePreset,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) List<String> paymentProviders,
            @RequestParam(required = false) List<Long> packageIds,
            @RequestParam(required = false) List<Integer> durations,
            @RequestParam(required = false) String platform,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        DashboardRange range = DashboardRange.of(datePreset, dateFrom, dateTo);
        return dashboardListService.payments(range.from(), range.to(),
                new PaymentFilter(paymentProviders, packageIds, durations, platform, q), sort, page, size);
    }

    @Operation(summary = "The same payments as CSV")
    @GetMapping(value = "/payments/export", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<String> exportPayments(
            @RequestParam(defaultValue = "LAST_30_DAYS") DashboardRange.Preset datePreset,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) List<String> paymentProviders,
            @RequestParam(required = false) List<Long> packageIds,
            @RequestParam(required = false) List<Integer> durations,
            @RequestParam(required = false) String platform,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) List<Long> ids) {
        DashboardRange range = DashboardRange.of(datePreset, dateFrom, dateTo);
        return csv("payments", range, dashboardListService.paymentsCsv(range.from(), range.to(),
                new PaymentFilter(paymentProviders, packageIds, durations, platform, q), sort, ids));
    }

    @Operation(summary = "Refunds, read only",
            description = "A refund belongs to the day the bank confirmed it, or to the day it was started until then. "
                    + "sort: refundedAt_desc (default), refundedAt_asc, amount_desc, amount_asc.")
    @GetMapping("/refunds")
    public DashboardPage<DashboardRefundRow, DashboardRefundRow.Summary> refunds(
            @RequestParam(defaultValue = "LAST_30_DAYS") DashboardRange.Preset datePreset,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) String bankStatus,
            @RequestParam(required = false) List<String> types,
            @RequestParam(required = false) List<String> paymentProviders,
            @RequestParam(required = false) List<Long> packageIds,
            @RequestParam(required = false) List<Long> adminUserIds,
            @RequestParam(defaultValue = "false") boolean onlyAfterVisits,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        DashboardRange range = DashboardRange.of(datePreset, dateFrom, dateTo);
        return dashboardListService.refunds(range.from(), range.to(), new RefundFilter(bankStatus, types,
                paymentProviders, packageIds, adminUserIds, onlyAfterVisits, q), sort, page, size);
    }

    @Operation(summary = "The same refunds as CSV")
    @GetMapping(value = "/refunds/export", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<String> exportRefunds(
            @RequestParam(defaultValue = "LAST_30_DAYS") DashboardRange.Preset datePreset,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) String bankStatus,
            @RequestParam(required = false) List<String> types,
            @RequestParam(required = false) List<String> paymentProviders,
            @RequestParam(required = false) List<Long> packageIds,
            @RequestParam(required = false) List<Long> adminUserIds,
            @RequestParam(defaultValue = "false") boolean onlyAfterVisits,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) List<Long> ids) {
        DashboardRange range = DashboardRange.of(datePreset, dateFrom, dateTo);
        return csv("refunds", range, dashboardListService.refundsCsv(range.from(), range.to(), new RefundFilter(
                bankStatus, types, paymentProviders, packageIds, adminUserIds, onlyAfterVisits, q), sort, ids));
    }

    private static ResponseEntity<String> csv(String name, DashboardRange range, String content) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=" + name + "_" + range.from() + "_" + range.to() + ".csv")
                .body(content);
    }

    @Operation(summary = "Dashboard customers list with platform / registration / purchase columns")
    @GetMapping("/customers")
    public ResponseEntity<DashboardCustomerPage> customers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long packageId,
            @RequestParam(required = false) Integer packageDuration,
            @RequestParam(required = false) String subscriptionStatus,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String platform,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate registrationFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate registrationTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate purchaseFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate purchaseTo) {
        return ResponseEntity.ok(dashboardCustomerService.list(
                page, size, packageId, packageDuration, subscriptionStatus, sort, search,
                platform, registrationFrom, registrationTo, purchaseFrom, purchaseTo));
    }

    @Operation(summary = "List saved dashboard filter views for the current admin")
    @GetMapping("/views")
    public ResponseEntity<List<DashboardSavedViewResponse>> listViews() {
        return ResponseEntity.ok(dashboardSavedViewService.list(requireAdminId()));
    }

    @Operation(summary = "Create a saved dashboard filter view")
    @PostMapping("/views")
    public ResponseEntity<DashboardSavedViewResponse> createView(@Valid @RequestBody DashboardSavedViewRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(dashboardSavedViewService.create(requireAdminId(), request));
    }

    @Operation(summary = "Delete a saved dashboard filter view")
    @DeleteMapping("/views/{viewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteView(@PathVariable Long viewId) {
        dashboardSavedViewService.delete(requireAdminId(), viewId);
    }

    private static Long requireAdminId() {
        Long id = UserContext.getCurrentUserId();
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing admin identity");
        }
        return id;
    }
}
