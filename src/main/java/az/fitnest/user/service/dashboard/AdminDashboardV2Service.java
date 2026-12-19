package az.fitnest.user.service.dashboard;

import az.fitnest.user.client.dashboard.DashboardSiblingClient;
import az.fitnest.user.client.dashboard.DashboardSources.AppQrScans;
import az.fitnest.user.client.dashboard.DashboardSources.DurationCount;
import az.fitnest.user.client.dashboard.DashboardSources.HomeGymCount;
import az.fitnest.user.client.dashboard.DashboardSources.Income;
import az.fitnest.user.client.dashboard.DashboardSources.Obligations;
import az.fitnest.user.client.dashboard.DashboardSources.PackageCard;
import az.fitnest.user.client.dashboard.DashboardSources.PaymentRecord;
import az.fitnest.user.client.dashboard.DashboardSources.QrScans;
import az.fitnest.user.client.dashboard.DashboardSources.Subscriptions;
import az.fitnest.user.client.dashboard.DashboardSources.TopGyms;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardAppQrBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardCustomersBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardFinanceBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardGymRow;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardNetRemainder;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardPackageCardBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardPackagesTotalBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardPendingRefunds;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardQrBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardRefundsBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardSubscriptionsBlock;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardTopGymBlock;
import az.fitnest.user.dto.response.UserStatisticsResponse;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import az.fitnest.user.service.AdminUserService;
import az.fitnest.user.service.CustomerDirectory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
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
    private static final int OBLIGATION_GYMS = 10;

    private final DashboardSiblingClient siblingClient;
    private final AdminUserService adminUserService;
    private final IdentityAnalyticsGrpcClient identityAnalyticsClient;
    private final CustomerDirectory customerDirectory;
    private final DashboardListService listService;

    /** Both days inclusive. A summary with a failed block is not cached, so the next load retries it. */
    @Cacheable(cacheNames = "dashboard-v2-summary", key = "{#from, #to}", unless = "!#result.blockErrors().isEmpty()")
    public DashboardSummaryResponse getSummary(LocalDate from, LocalDate to) {
        Sources sources = load(from, to);
        Map<Long, Long> homeGyms = sources.homeGyms.stream()
                .collect(Collectors.toMap(HomeGymCount::gymId, HomeGymCount::count));
        return new DashboardSummaryResponse(
                finance(sources, homeGyms),
                customers(sources, from, to),
                subscriptions(sources.subscriptions),
                packagesTotal(sources.subscriptions, sources.income),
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
                           RegistrationHistory registrations, List<PaymentRecord> payments,
                           Double obligationFromRefunded, Queue<String> failed) {}

    /** The calls do not depend on each other, so the page waits for the slowest one, not for their sum. */
    private Sources load(LocalDate from, LocalDate to) {
        // Without this list the numbers would include the team, so its failure fails the request.
        Set<Long> team = customerDirectory.teamIds();
        LocalDate previousFrom = previousFrom(from, to);
        Queue<String> failed = new ConcurrentLinkedQueue<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Loader loader = new Loader(executor, RequestContextHolder.getRequestAttributes(), failed);
            var income = loader.start("income", () -> siblingClient.fetchIncomeSummary(from, to, team));
            var obligations = loader.start("obligations", () -> siblingClient.fetchGymObligations(from, to, team));
            var subscriptions = loader.start("subscriptions",
                    () -> siblingClient.fetchSubscriptionSummary(from, to, customerDirectory.notCustomerIds()));
            var topGyms = loader.start("topGyms", () -> siblingClient.fetchTopGyms(from, to, team));
            var qr = loader.start("qrScans", () -> siblingClient.fetchQrScans(from, to, team));
            var homeGyms = loader.start("homeGym", () -> siblingClient.fetchHomeGymCounts(team));
            var customers = loader.start("customers", adminUserService::getUserStatistics);
            var registrations = loader.start("registrations", () -> RegistrationHistory.of(
                    identityAnalyticsClient.getRegistrations(previousFrom, LocalDate.now(BAKU)),
                    customerDirectory.customerIds()));
            var payments = loader.start("conversion", () -> siblingClient.fetchPayments(previousFrom, to, team));
            var refunded = loader.start("refunds", () -> listService.obligationFromRefunded(from, to, team));
            return new Sources(income.join(), obligations.join(), subscriptions.join(), topGyms.join(), qr.join(),
                    homeGyms.thenApply(counts -> counts == null ? List.<HomeGymCount>of() : counts).join(),
                    customers.join(), registrations.join(), payments.join(), refunded.join(), failed);
        }
    }

    /** Shared with {@link AdminCustomersSummaryService}. */
    record Loader(ExecutorService executor, RequestAttributes request, Queue<String> failed) {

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

    private static DashboardFinanceBlock finance(Sources sources, Map<Long, Long> homeGyms) {
        Income income = sources.income;
        Obligations obligations = sources.obligations;
        double out = obligations == null ? 0 : obligations.totalObligation();
        boolean both = income != null && obligations != null;
        List<DashboardGymRow> gyms = obligations == null ? List.of() : obligations.gyms().stream()
                .limit(OBLIGATION_GYMS)
                .map(g -> new DashboardGymRow(g.gymId(), g.gymName(), g.qrCount(),
                        homeGyms.getOrDefault(g.gymId(), 0L), g.amount()))
                .toList();
        return new DashboardFinanceBlock(
                income == null ? 0 : income.totalIncome(),
                income == null ? null : income.incomeDeltaPct(),
                income == null ? null : new DashboardRefundsBlock(
                        income.refundAmount(),
                        income.refundCount(),
                        income.refundCount() - income.previousRefundCount(),
                        DashboardListService.refundRate(income.refundAmount(), income.paidAmount()),
                        new DashboardPendingRefunds(income.pendingRefundCount(), income.pendingRefundAmount()),
                        income.refundSparkline()),
                out,
                obligations == null ? null : obligations.obligationDeltaPct(),
                sources.obligationFromRefunded == null ? 0 : sources.obligationFromRefunded,
                !both ? null : new DashboardNetRemainder(income.paidAmount(), income.refundAmount(),
                        income.totalIncome(), out, income.totalIncome() - out),
                !both ? null : changePct(income.totalIncome() - out,
                        income.previousIncome() - obligations.previousObligation()),
                income == null ? 0 : income.pendingBnplAmount(),
                gyms,
                income == null ? List.of() : income.sparkline(),
                obligations == null ? List.of() : obligations.sparkline(),
                both ? difference(income.sparkline(), obligations.sparkline()) : List.of());
    }

    private static DashboardCustomersBlock customers(Sources sources, LocalDate from, LocalDate to) {
        Subscriptions subscriptions = sources.subscriptions;
        long active = subscriptions == null ? 0 : subscriptions.activeCount();
        Long activeDelta = subscriptions == null ? null : subscriptions.activeDelta();
        List<Double> activeByDay = subscriptions == null ? List.of() : subscriptions.activeSparkline();
        long total = sources.customers == null ? 0 : sources.customers.totalUsers();
        RegistrationHistory history = sources.registrations;
        if (history == null) {
            return new DashboardCustomersBlock(total, null, List.of(), active, activeDelta, activeByDay, null, null,
                    null, null, null, null, List.of(), List.of());
        }
        Funnel now = funnel(sources, from, to);
        Funnel before = funnel(sources, previousFrom(from, to), from.minusDays(1));
        Double conversion = now == null ? null : now.conversion();
        Double conversionDelta = conversion == null || before == null || before.conversion() == null
                ? null : round1(conversion - before.conversion());
        Long registered = now == null ? null : now.registered();
        Double registeredDelta = now == null || before == null ? null : changePct(now.registered(), before.registered());
        Long paid = now == null ? null : now.paid();
        Double paidDelta = now == null || before == null ? null : changePct(now.paid(), before.paid());
        List<Double> registeredByDay = now == null ? List.of() : now.registeredByDay();
        List<Double> paidByDay = now == null ? List.of() : now.paidByDay();
        if (sources.customers == null) {
            return new DashboardCustomersBlock(
                    0, null, List.of(), active, activeDelta, activeByDay, conversion, conversionDelta,
                    registered, registeredDelta, paid, paidDelta, registeredByDay, paidByDay);
        }
        // The total is today's, so registrations after the period are taken off as well.
        LocalDate today = LocalDate.now(BAKU);
        long totalAtEnd = to.isBefore(today) ? total - history.count(to.plusDays(1), today) : total;
        return new DashboardCustomersBlock(
                total,
                changePct(totalAtEnd, totalAtEnd - history.count(from, to)),
                history.totals(from, to, totalAtEnd),
                active,
                activeDelta,
                activeByDay,
                conversion,
                conversionDelta,
                registered,
                registeredDelta,
                paid,
                paidDelta,
                registeredByDay,
                paidByDay);
    }

    /** Who registered on these days, and who of them also paid on these days, in total and per day. */
    private record Funnel(long registered, long paid, List<Double> registeredByDay, List<Double> paidByDay) {
        /** Null when nobody registered. */
        Double conversion() {
            return registered == 0 ? null : round1(paid * 100.0 / registered);
        }
    }

    /** Null without payments, so a failed source never reads as nobody paying. */
    private static Funnel funnel(Sources sources, LocalDate from, LocalDate to) {
        if (sources.payments == null) {
            return null;
        }
        Set<Long> registered = sources.registrations.userIds(from, to);
        // Each registrant's first payment day in the period.
        Map<Long, LocalDate> firstPaid = new HashMap<>();
        for (PaymentRecord payment : sources.payments) {
            LocalDate day = payment.paidAt().toLocalDate();
            if (!day.isBefore(from) && !day.isAfter(to) && registered.contains(payment.userId())) {
                firstPaid.merge(payment.userId(), day, (a, b) -> a.isBefore(b) ? a : b);
            }
        }
        Map<LocalDate, Long> paidOn = firstPaid.values().stream()
                .collect(Collectors.groupingBy(day -> day, Collectors.counting()));
        List<Double> registeredByDay = new ArrayList<>();
        List<Double> paidByDay = new ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            registeredByDay.add((double) sources.registrations.count(day, day));
            paidByDay.add((double) paidOn.getOrDefault(day, 0L));
        }
        return new Funnel(registered.size(), firstPaid.size(), registeredByDay, paidByDay);
    }

    private static DashboardSubscriptionsBlock subscriptions(Subscriptions s) {
        if (s == null) {
            return null;
        }
        return new DashboardSubscriptionsBlock(
                Math.round(s.sparkline().stream().mapToDouble(Double::doubleValue).sum()),
                s.activeDeltaPct(), s.sparkline(), s.last7DaysCount(),
                s.frozenCount(), s.frozenDelta(), s.frozenSparkline(),
                s.endedInPeriod(), s.endedDelta(), s.endedSparkline(),
                s.renewedInPeriod(), s.renewedDelta(), s.renewedSparkline(),
                s.expiringSparkline() == null ? List.of() : s.expiringSparkline());
    }

    private static List<DashboardPackageCardBlock> packageCards(Subscriptions subscriptions, Income income) {
        if (subscriptions == null) {
            return List.of();
        }
        return subscriptions.packageCards().stream()
                .map(c -> new DashboardPackageCardBlock(
                        c.packageId(), c.packageName(), c.activeCount(), c.activeDelta(), c.frozenCount(),
                        c.last7DaysCount(), c.endingIn30DaysCount(), c.sharePct(), shares(c.durations(), c.activeCount()),
                        income == null ? null : income.incomeByPackage().getOrDefault(c.packageId(), 0.0)))
                .toList();
    }

    private static DashboardPackagesTotalBlock packagesTotal(Subscriptions subscriptions, Income income) {
        if (subscriptions == null) {
            return null;
        }
        List<PackageCard> cards = subscriptions.packageCards();
        Map<Integer, Long> byMonths = cards.stream().flatMap(card -> card.durations().stream()).collect(
                Collectors.groupingBy(DurationCount::months, TreeMap::new, Collectors.summingLong(DurationCount::count)));
        return new DashboardPackagesTotalBlock(
                subscriptions.activeCount(),
                subscriptions.activeDelta(),
                shares(byMonths.entrySet().stream().map(e -> new DurationCount(e.getKey(), e.getValue())).toList(),
                        subscriptions.activeCount()),
                cards.stream().mapToLong(PackageCard::last7DaysCount).sum(),
                cards.stream().mapToLong(PackageCard::endingIn30DaysCount).sum(),
                income == null ? null : income.totalIncome());
    }

    private static List<DashboardSummaryResponse.DurationCount> shares(List<DurationCount> durations, long active) {
        return durations.stream().map(d -> new DashboardSummaryResponse.DurationCount(
                d.months(), d.count(), round1(percent(d.count(), active)))).toList();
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
