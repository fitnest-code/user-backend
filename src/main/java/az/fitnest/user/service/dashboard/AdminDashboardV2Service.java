package az.fitnest.user.service.dashboard;

import az.fitnest.user.client.dashboard.DashboardSiblingClient;
import az.fitnest.user.client.dashboard.DashboardSources.AppQrScans;
import az.fitnest.user.client.dashboard.DashboardSources.HomeGymCount;
import az.fitnest.user.client.dashboard.DashboardSources.Income;
import az.fitnest.user.client.dashboard.DashboardSources.Obligations;
import az.fitnest.user.client.dashboard.DashboardSources.PackageCard;
import az.fitnest.user.client.dashboard.DashboardSources.QrScans;
import az.fitnest.user.client.dashboard.DashboardSources.Subscriptions;
import az.fitnest.user.client.dashboard.DashboardSources.TopGyms;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardAppQrBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardCustomersBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardFinanceBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardGymRow;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardPackageCardBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardQrBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardSubscriptionsBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardTopGymBlock;
import az.fitnest.user.dto.response.UserStatisticsResponse;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import az.fitnest.user.service.AdminUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminDashboardV2Service {

    private static final ZoneId BAKU = ZoneId.of("Asia/Baku");
    private static final int OBLIGATION_GYMS = 4;

    private final DashboardSiblingClient siblingClient;
    private final AdminUserService adminUserService;
    private final IdentityAnalyticsGrpcClient identityAnalyticsClient;

    /** Both days inclusive. A summary with a failed block is not cached, so the next load retries it. */
    @Cacheable(cacheNames = "dashboard-v2-summary", key = "{#from, #to}", unless = "!#result.blockErrors().isEmpty()")
    public DashboardSummaryResponse getSummary(LocalDate from, LocalDate to) {
        Sources sources = load(from, to);
        Map<Long, Long> homeGyms = sources.homeGyms.stream()
                .collect(Collectors.toMap(HomeGymCount::gymId, HomeGymCount::count));
        return new DashboardSummaryResponse(
                finance(sources.income, sources.obligations, homeGyms),
                customers(sources, from, to),
                subscriptions(sources.subscriptions),
                packageCards(sources.subscriptions, sources.income),
                qr(sources.qr),
                topGyms(sources.topGyms, sources.subscriptions, homeGyms),
                List.copyOf(sources.failed),
                from.toString(),
                to.toString());
    }

    /** What the other services answered; a failed one is null (or empty) and named in {@code failed}. */
    private record Sources(Income income, Obligations obligations, Subscriptions subscriptions, TopGyms topGyms,
                           QrScans qr, List<HomeGymCount> homeGyms, UserStatisticsResponse customers,
                           RegistrationHistory registrations, Queue<String> failed) {}

    /** The calls do not depend on each other, so the page waits for the slowest one, not for their sum. */
    private Sources load(LocalDate from, LocalDate to) {
        Queue<String> failed = new ConcurrentLinkedQueue<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Loader loader = new Loader(executor, RequestContextHolder.getRequestAttributes(), failed);
            var income = loader.start("income", () -> siblingClient.fetchIncomeSummary(from, to));
            var obligations = loader.start("obligations", () -> siblingClient.fetchGymObligations(from, to));
            var subscriptions = loader.start("subscriptions", () -> siblingClient.fetchSubscriptionSummary(from, to));
            var topGyms = loader.start("topGyms", () -> siblingClient.fetchTopGyms(from, to));
            var qr = loader.start("qrScans", () -> siblingClient.fetchQrScans(from, to));
            var homeGyms = loader.start("homeGym", siblingClient::fetchHomeGymCounts);
            var customers = loader.start("customers", adminUserService::getUserStatistics);
            var registrations = loader.start("registrations", () -> RegistrationHistory.of(
                    identityAnalyticsClient.getDailyCustomerGrowth(previousFrom(from, to), LocalDate.now(BAKU))));
            return new Sources(income.join(), obligations.join(), subscriptions.join(), topGyms.join(), qr.join(),
                    homeGyms.thenApply(counts -> counts == null ? List.<HomeGymCount>of() : counts).join(),
                    customers.join(), registrations.join(), failed);
        }
    }

    private record Loader(ExecutorService executor, RequestAttributes request, Queue<String> failed) {

        <T> CompletableFuture<T> start(String block, Supplier<T> call) {
            return CompletableFuture.supplyAsync(() -> {
                // The sibling client forwards the caller's identity headers from the current request.
                RequestContextHolder.setRequestAttributes(request);
                try {
                    return call.get();
                } catch (Exception e) {
                    log.warn("dashboard {} failed: {}", block, e.getMessage());
                    failed.add(block);
                    return null;
                } finally {
                    RequestContextHolder.resetRequestAttributes();
                }
            }, executor);
        }
    }

    private static DashboardFinanceBlock finance(Income income, Obligations obligations, Map<Long, Long> homeGyms) {
        double in = income == null ? 0 : income.totalIncome();
        double out = obligations == null ? 0 : obligations.totalObligation();
        boolean both = income != null && obligations != null;
        double net = in - out;
        double previousNet = both ? income.previousIncome() - obligations.previousObligation() : 0;
        List<DashboardGymRow> gyms = obligations == null ? List.of() : obligations.gyms().stream()
                .limit(OBLIGATION_GYMS)
                .map(g -> new DashboardGymRow(g.gymId(), g.gymName(), g.qrCount(),
                        homeGyms.getOrDefault(g.gymId(), 0L), g.amount()))
                .toList();
        return new DashboardFinanceBlock(
                in,
                income == null ? null : income.incomeDeltaPct(),
                out,
                obligations == null ? null : obligations.obligationDeltaPct(),
                net,
                changePct(net, previousNet),
                in > 0 ? round1(net / in * 100) : 0,
                income == null ? 0 : income.refundAmount(),
                income == null ? 0 : income.pendingBnplAmount(),
                gyms,
                income == null ? List.of() : income.sparkline(),
                obligations == null ? List.of() : obligations.sparkline(),
                both ? difference(income.sparkline(), obligations.sparkline()) : List.of());
    }

    private static DashboardCustomersBlock customers(Sources sources, LocalDate from, LocalDate to) {
        RegistrationHistory history = sources.registrations == null
                ? new RegistrationHistory(Map.of()) : sources.registrations;
        long registered = history.count(from, to);
        Double newDelta = changePct(registered, history.count(previousFrom(from, to), from.minusDays(1)));
        List<Double> newByDay = history.between(from, to);
        UserStatisticsResponse stats = sources.customers;
        if (stats == null) {
            return new DashboardCustomersBlock(0, null, List.of(), 0, null, registered, newDelta, newByDay, 0, null);
        }

        long total = stats.totalUsers();
        long active = stats.activeOrFrozenSubscriptions();
        Long activeBefore = activeBefore(active, sources.subscriptions);
        Double activeDelta = activeBefore == null ? null : changePct(active, activeBefore);
        double conversion = percent(active, total);
        if (sources.registrations == null) {
            return new DashboardCustomersBlock(
                    total, null, List.of(), active, activeDelta, 0, null, List.of(), round1(conversion), null);
        }
        // The total is today's, so registrations after the period are taken off as well.
        LocalDate today = LocalDate.now(BAKU);
        long totalAtEnd = to.isBefore(today) ? total - history.count(to.plusDays(1), today) : total;
        long totalBefore = totalAtEnd - registered;
        return new DashboardCustomersBlock(
                total,
                changePct(totalAtEnd, totalBefore),
                history.totals(from, to, totalAtEnd),
                active,
                activeDelta,
                registered,
                newDelta,
                newByDay,
                round1(conversion),
                activeBefore == null || totalBefore <= 0
                        ? null : round1(conversion - percent(activeBefore, totalBefore)));
    }

    /** Active customers before the period, or null while that day is not recorded. */
    private static Long activeBefore(long active, Subscriptions subscriptions) {
        return subscriptions == null || subscriptions.activeDelta() == null
                ? null : active - subscriptions.activeDelta() - subscriptions.frozenDelta();
    }

    private static DashboardSubscriptionsBlock subscriptions(Subscriptions s) {
        if (s == null) {
            return null;
        }
        return new DashboardSubscriptionsBlock(
                Math.round(s.sparkline().stream().mapToDouble(Double::doubleValue).sum()),
                s.activeDeltaPct(), s.sparkline(), s.last7DaysCount(),
                s.activeCount(), s.activeDelta(), s.activeSparkline(),
                s.frozenCount(), s.frozenDelta(), s.frozenSparkline(),
                s.endedInPeriod(), s.endedDelta(), s.endedSparkline(),
                s.renewedInPeriod(), s.renewedDelta(), s.renewedSparkline());
    }

    private static List<DashboardPackageCardBlock> packageCards(Subscriptions subscriptions, Income income) {
        if (subscriptions == null) {
            return List.of();
        }
        return subscriptions.packageCards().stream()
                .map(c -> new DashboardPackageCardBlock(
                        c.packageId(), c.packageName(), c.activeCount(), c.activeDelta(), c.frozenCount(),
                        c.last7DaysCount(), c.endingIn30DaysCount(), c.sharePct(), c.durations(),
                        income == null ? null : income.incomeByPackage().getOrDefault(c.packageId(), 0.0)))
                .toList();
    }

    private static DashboardQrBlock qr(QrScans qr) {
        return qr == null ? null : new DashboardQrBlock(
                qr.totalScans(), qr.percentageChange(), qr.sparkline(), appQr(qr.light()), appQr(qr.dark()));
    }

    private static DashboardAppQrBlock appQr(AppQrScans scans) {
        return new DashboardAppQrBlock(scans.total(), scans.inPeriod(), scans.deltaPct(), scans.sparkline());
    }

    private static List<DashboardTopGymBlock> topGyms(
            TopGyms topGyms, Subscriptions subscriptions, Map<Long, Long> homeGyms) {
        if (topGyms == null) {
            return List.of();
        }
        List<PackageCard> plans = subscriptions == null ? List.of() : subscriptions.packageCards();
        return topGyms.gyms().stream()
                .map(g -> new DashboardTopGymBlock(
                        g.gymId(), g.gymName(), g.category(), planLabel(g.packageIds(), plans), g.qrCount(),
                        g.uniqueCustomers(), homeGyms.getOrDefault(g.gymId(), 0L), g.amount(), g.trendPct()))
                .toList();
    }

    /** "Silver+" for a plan and every higher one, otherwise the names. */
    static String planLabel(Set<Long> packageIds, List<PackageCard> plansInTierOrder) {
        List<PackageCard> open = plansInTierOrder.stream().filter(p -> packageIds.contains(p.packageId())).toList();
        int skipped = plansInTierOrder.size() - open.size();
        if (open.size() > 1 && open.equals(plansInTierOrder.subList(skipped, plansInTierOrder.size()))) {
            return open.getFirst().packageName() + "+";
        }
        return open.stream().map(PackageCard::packageName).collect(Collectors.joining(", "));
    }

    private static List<Double> difference(List<Double> a, List<Double> b) {
        return IntStream.range(0, Math.min(a.size(), b.size())).mapToObj(i -> a.get(i) - b.get(i)).toList();
    }

    /** First day of the equally long period just before this one. */
    private static LocalDate previousFrom(LocalDate from, LocalDate to) {
        return from.minusDays(ChronoUnit.DAYS.between(from, to) + 1);
    }

    /** Null when there is nothing to compare with; a percentage of zero or of a loss says nothing. */
    private static Double changePct(double current, double previous) {
        return previous > 0 ? (current - previous) / previous * 100 : null;
    }

    private static double percent(long part, long whole) {
        return whole > 0 ? part * 100.0 / whole : 0;
    }

    private static double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
