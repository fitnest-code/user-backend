package az.fitnest.user.service.admin;

import az.fitnest.order.grpc.admin.CustomerPlan;
import az.fitnest.order.grpc.admin.PlanState;
import az.fitnest.user.client.AdminCustomerPlanClient;
import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.dto.PaginatedResponse;
import az.fitnest.user.dto.response.admin.AdminCustomerRow;
import az.fitnest.user.grpc.UserResponse;
import az.fitnest.user.model.entity.UserProfile;
import az.fitnest.user.service.AdminUserService;
import az.fitnest.user.service.CustomerDirectory;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Admin customers table. Filters and paging are shared with the other user lists; each page then costs
 * exactly two calls, in parallel: identity (phone, account status) and order (plan, duration, state),
 * each a single batch for the whole page.
 */
@Service
@RequiredArgsConstructor
public class AdminCustomerListService {

    private static final List<String> CUSTOMERS = List.of(CustomerDirectory.CUSTOMER_ROLE);
    private static final ExecutorService CALLS = Executors.newVirtualThreadPerTaskExecutor();

    private final AdminUserService adminUserService;
    private final IdentityGrpcClient identityGrpcClient;
    private final AdminCustomerPlanClient planClient;

    @Cacheable(value = "admin-customers", key = "{#pageable.pageNumber, #pageable.pageSize, #packageId, #packageDuration, #subscriptionStatus, #sort, #search, #registrationFrom, #registrationTo}")
    public PaginatedResponse<AdminCustomerRow> list(Pageable pageable, Long packageId, Integer packageDuration, String subscriptionStatus,
                                                    String sort, String search, LocalDate registrationFrom, LocalDate registrationTo) {
        return adminUserService.pageUsers(pageable, packageId, packageDuration, subscriptionStatus, sort, search, CUSTOMERS,
                registrationFrom, registrationTo, this::rows);
    }

    /** A failed lookup fails the page: a row without its plan or status would look like a real "none". */
    List<AdminCustomerRow> rows(List<UserProfile> profiles) {
        if (profiles.isEmpty()) return List.of();
        List<Long> ids = profiles.stream().map(UserProfile::getUserId).toList();
        CompletableFuture<Map<Long, UserResponse>> accounts = CompletableFuture.supplyAsync(() -> identityGrpcClient.getUsersByIds(ids)
                .stream().collect(Collectors.toMap(UserResponse::getUserId, Function.identity(), (a, b) -> a)), CALLS);
        // Order is called on the request thread so it carries the request id; identity runs alongside it.
        Map<Long, CustomerPlan> planByUser = planClient.plansOf(ids);
        Map<Long, UserResponse> accountById = joinUnwrapped(accounts);
        return profiles.stream().map(p -> row(p, accountById.get(p.getUserId()), planByUser.get(p.getUserId()))).toList();
    }

    /** Rethrows the call's own error (e.g. gRPC UNAVAILABLE), so the API maps it to 503 rather than a generic 500. */
    private static <T> T joinUnwrapped(CompletableFuture<T> call) {
        try {
            return call.join();
        } catch (java.util.concurrent.CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) throw cause;
            throw e;
        }
    }

    static AdminCustomerRow row(UserProfile profile, UserResponse account, CustomerPlan plan) {
        return new AdminCustomerRow(
                profile.getUserId(),
                fullName(profile),
                account != null ? blankToNull(account.getMobile()) : null,
                blankToNull(profile.getEmail() != null ? profile.getEmail() : account != null ? account.getEmail() : null),
                account != null ? blankToNull(account.getStatus()) : null,
                plan != null ? stateName(plan.getState()) : null,
                plan != null ? plan.getPackageId() : null,
                plan != null ? blankToNull(plan.getPackageName()) : null,
                plan != null && plan.getDurationMonths() > 0 ? plan.getDurationMonths() : null);
    }

    private static String stateName(PlanState state) {
        return switch (state) {
            case PLAN_STATE_ACTIVE -> "ACTIVE";
            case PLAN_STATE_FROZEN -> "FROZEN";
            case PLAN_STATE_FINISHED -> "FINISHED";
            default -> null;
        };
    }

    private static String fullName(UserProfile profile) {
        String name = ((profile.getFirstName() != null ? profile.getFirstName() : "") + " "
                + (profile.getLastName() != null ? profile.getLastName() : "")).trim();
        return name.isEmpty() ? null : name;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
