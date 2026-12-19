package az.fitnest.user.service.dashboard;

import az.fitnest.user.client.dashboard.DashboardSiblingClient;
import az.fitnest.user.client.dashboard.DashboardSources.Subscriptions;
import az.fitnest.user.dto.admin.CustomersSummaryResponse;
import az.fitnest.user.dto.admin.CustomersSummaryResponse.Trends;
import az.fitnest.user.dto.response.UserStatisticsResponse;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import az.fitnest.user.service.AdminUserService;
import az.fitnest.user.service.CustomerDirectory;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;

/** Cards and trend lines for the admin customers page (/admin/v1/customers/summary). */
@Service
@RequiredArgsConstructor
public class AdminCustomersSummaryService {

    static final int DAYS = 30;
    private static final ZoneId BAKU = ZoneId.of("Asia/Baku");

    private final AdminUserService adminUserService;
    private final DashboardSiblingClient siblingClient;
    private final IdentityAnalyticsGrpcClient identityAnalyticsClient;
    private final CustomerDirectory customerDirectory;

    /**
     * The sources are independent, so they run at the same time: the page waits for the slowest one.
     * Same answer for every admin, so one entry; a failed trend source is not cached.
     */
    @Cacheable(value = "admin-customers-summary", key = "'all'",
            unless = "#result.trends().total().isEmpty() or #result.trends().active().isEmpty()")
    public CustomersSummaryResponse getSummary() {
        LocalDate to = LocalDate.now(BAKU);
        LocalDate from = to.minusDays(DAYS - 1);
        Subscriptions subs;
        RegistrationHistory registrations;
        UserStatisticsResponse stats;
        long pendingRegistration;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            // Trend lines are decoration: a failed source leaves its lines empty (Loader returns null).
            var loader = new AdminDashboardV2Service.Loader(
                    executor, RequestContextHolder.getRequestAttributes(), new ConcurrentLinkedQueue<>());
            var customers = loader.start("customerIds", customerDirectory::customerIds);
            var subsCall = loader.start("subscriptions", () -> {
                Set<Long> ids = customers.join();
                return ids == null ? null
                        : siblingClient.fetchSubscriptionSummary(from, to, customerDirectory.notCustomerIds(ids));
            });
            var registrationsCall = loader.start("registrations", () -> {
                Set<Long> ids = customers.join();
                return ids == null ? null
                        : RegistrationHistory.of(identityAnalyticsClient.getRegistrations(from, to), ids);
            });
            // The counts are the page's main content, so their failure fails the request.
            stats = adminUserService.getUserStatistics();
            pendingRegistration = customerDirectory.pendingRegistrationIds().size();
            subs = subsCall.join();
            registrations = registrationsCall.join();
        }
        Trends trends = new Trends(
                registrations == null ? List.of() : registrations.totals(from, to, stats.totalUsers()),
                subs == null || subs.expiringSparkline() == null ? List.of() : subs.expiringSparkline(),
                subs == null ? List.of() : subs.endedSparkline(),
                subs == null ? List.of() : subs.activeSparkline(),
                subs == null ? List.of() : subs.frozenSparkline());
        return new CustomersSummaryResponse(stats.totalUsers(), stats.usersWithLast7Days(),
                stats.finishedSubscriptions(), stats.activeSubscriptions(), stats.frozenSubscriptions(),
                pendingRegistration, trends, from.toString(), to.toString());
    }
}
