package az.fitnest.user.service.dashboard;

import az.fitnest.identity.grpc.Registration;
import az.fitnest.user.client.dashboard.DashboardSiblingClient;
import az.fitnest.user.client.dashboard.DashboardSources.AppQrScans;
import az.fitnest.user.client.dashboard.DashboardSources.GymObligation;
import az.fitnest.user.client.dashboard.DashboardSources.HomeGymCount;
import az.fitnest.user.client.dashboard.DashboardSources.Income;
import az.fitnest.user.client.dashboard.DashboardSources.Obligations;
import az.fitnest.user.client.dashboard.DashboardSources.DurationCount;
import az.fitnest.user.client.dashboard.DashboardSources.PackageCard;
import az.fitnest.user.client.dashboard.DashboardSources.PaymentRecord;
import az.fitnest.user.client.dashboard.DashboardSources.QrScans;
import az.fitnest.user.client.dashboard.DashboardSources.Subscriptions;
import az.fitnest.user.client.dashboard.DashboardSources.TopGym;
import az.fitnest.user.client.dashboard.DashboardSources.TopGyms;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardNetRemainder;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardPendingRefunds;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DashboardRefundsBlock;
import az.fitnest.user.dto.response.UserStatisticsResponse;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import az.fitnest.user.service.AdminUserService;
import az.fitnest.user.service.CustomerDirectory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdminDashboardV2ServiceTest {

    /** A period that ended yesterday, so today's registrations fall outside it. */
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Baku"));
    private static final LocalDate TO = TODAY.minusDays(1);
    private static final LocalDate FROM = TODAY.minusDays(2);
    private static final Set<Long> TEAM = Set.of(99L);
    private static final Set<Long> NOT_CUSTOMERS = Set.of(50L, 99L);
    private static final long STRANGER = 77;

    @Mock
    private DashboardSiblingClient siblingClient;
    @Mock
    private AdminUserService adminUserService;
    @Mock
    private IdentityAnalyticsGrpcClient identityAnalyticsClient;
    @Mock
    private CustomerDirectory customerDirectory;
    @Mock
    private DashboardListService listService;
    @InjectMocks
    private AdminDashboardV2Service service;

    @BeforeEach
    void allSourcesAnswer() {
        when(customerDirectory.teamIds()).thenReturn(TEAM);
        when(customerDirectory.notCustomerIds()).thenReturn(NOT_CUSTOMERS);
        when(customerDirectory.customerIds()).thenReturn(Set.of(1L, 2L, 3L, 4L, 5L));
        when(listService.obligationFromRefunded(FROM, TO, TEAM)).thenReturn(7.0);
        when(siblingClient.fetchIncomeSummary(FROM, TO, TEAM)).thenReturn(new Income(200, 100, 100.0, 250, 50, 2, 3, 1,
                30, 40, List.of(50.0, 150.0), List.of(0.0, 50.0), Map.of(1L, 120.0)));
        when(siblingClient.fetchPayments(FROM.minusDays(2), TO, TEAM)).thenReturn(List.of(
                payment(1L, FROM), payment(1L, TO), payment(2L, FROM.minusDays(1)), payment(4L, TO)));
        when(siblingClient.fetchGymObligations(FROM, TO, TEAM)).thenReturn(new Obligations(50, 40, 25.0, List.of(
                new GymObligation(1L, "A", 5, 20), new GymObligation(2L, "B", 4, 15), new GymObligation(3L, "C", 3, 8),
                new GymObligation(4L, "D", 2, 5), new GymObligation(5L, "E", 1, 2)), List.of(20.0, 30.0)));
        when(siblingClient.fetchSubscriptionSummary(FROM, TO, NOT_CUSTOMERS)).thenReturn(new Subscriptions(
                30, 10, 3, 2, 7, 50.0, List.of(1.0, 2.0),
                10L, List.of(25.0, 30.0), 5, List.of(6.0, 10.0), -1, List.of(3.0, 0.0), 1, List.of(0.0, 2.0),
                List.of(plan(1L, "Bronze"), plan(2L, "Silver"), plan(3L, "Gold")), List.of(4.0, 2.0)));
        when(siblingClient.fetchTopGyms(FROM, TO, TEAM)).thenReturn(new TopGyms(List.of(
                new TopGym(1L, "A", "Fitness", Set.of(2L, 3L), 5, 4, 20, null))));
        when(siblingClient.fetchQrScans(FROM, TO, TEAM)).thenReturn(new QrScans(15, 5.0, List.of(7.0, 8.0),
                new AppQrScans(812, 5, null, List.of(5.0)), new AppQrScans(90, 1, null, List.of(1.0))));
        when(siblingClient.fetchHomeGymCounts(TEAM)).thenReturn(List.of(new HomeGymCount(1L, 9)));
        UserStatisticsResponse stats = mock(UserStatisticsResponse.class);
        when(stats.totalUsers()).thenReturn(200L);
        when(adminUserService.getUserStatistics()).thenReturn(stats);
        when(identityAnalyticsClient.getRegistrations(FROM.minusDays(2), TODAY)).thenReturn(List.of(
                registration(4, FROM.minusDays(1)), registration(1, FROM), registration(2, TO), registration(3, TODAY),
                registration(STRANGER, TO)));
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void financeComparesEachAmountWithItsOwnPast() {
        var finance = service.getSummary(FROM, TO).finance();

        assertEquals(100.0, finance.incomeDeltaPct());
        assertEquals(25.0, finance.obligationDeltaPct());
        assertEquals(new DashboardNetRemainder(250, 50, 200, 50, 150), finance.netRemainder());
        assertEquals(new DashboardRefundsBlock(50, 2, -1, 20.0, new DashboardPendingRefunds(1, 30), List.of(0.0, 50.0)),
                finance.refunds());
        assertEquals(7.0, finance.obligationFromRefundedCustomers());
        assertEquals(150.0, finance.netDeltaPct());
        assertEquals(List.of(30.0, 120.0), finance.netSparkline());
        assertEquals(5, finance.obligationGyms().size());
        assertEquals(9, finance.obligationGyms().get(0).primaryGymSelectors());
    }

    @Test
    void customersAreCountedBackFromToday() {
        var customers = service.getSummary(FROM, TO).customers();

        // 200 today, one of them registered today; the stranger is a partner without a subscription.
        assertEquals(200, customers.totalCustomers());
        assertEquals(List.of(198.0, 199.0), customers.totalSparkline());
        assertEquals(2 * 100.0 / 197, customers.totalDeltaPct());
        assertEquals(30, customers.activeSubscriptions());
        assertEquals(10L, customers.activeDelta());
        // Customers 1 and 2 registered, only 1 also paid in the period; before it 4 registered but paid later.
        assertEquals(50.0, customers.conversionPct());
        assertEquals(50.0, customers.conversionDeltaPp());
        // The funnel behind it: 2 registered (1 before), 1 paid (none before), customer 1 first on FROM.
        assertEquals(2L, customers.registeredCount());
        assertEquals(100.0, customers.registeredDeltaPct());
        assertEquals(1L, customers.paidCount());
        assertNull(customers.paidDeltaPct());
        assertEquals(List.of(1.0, 1.0), customers.registeredSparkline());
        assertEquals(List.of(1.0, 0.0), customers.paidSparkline());
    }

    @Test
    void allPlansTogetherAddUp() {
        DashboardSummaryResponse res = service.getSummary(FROM, TO);
        var total = res.packagesTotal();

        assertEquals(30, total.activeCount());
        assertEquals(total.activeCount(), res.packageCards().stream().mapToLong(c -> c.activeCount()).sum());
        assertEquals(total.activeCount(), total.byDuration().stream().mapToLong(d -> d.count()).sum());
        assertEquals(new DashboardSummaryResponse.DurationCount(1, 24, 80.0), total.byDuration().get(0));
        assertEquals(6, total.newLast7Days());
        assertEquals(200.0, total.revenue());
    }

    @Test
    void plansCarryTheirIncomeAndGymsTheirPlans() {
        DashboardSummaryResponse res = service.getSummary(FROM, TO);

        assertEquals(120.0, res.packageCards().get(0).revenue());
        assertEquals(0.0, res.packageCards().get(1).revenue());
        assertEquals("Silver+", res.topGyms().get(0).packages());
        assertEquals(9, res.topGyms().get(0).primaryGymSelectors());
        assertEquals(3, res.subscriptions().startedInPeriod());
        assertEquals(List.of(4.0, 2.0), res.subscriptions().expiringSparkline());
        assertTrue(res.blockErrors().isEmpty());
    }

    @Test
    void aFailedSourceOnlyCostsItsOwnNumbers() {
        when(siblingClient.fetchIncomeSummary(any(), any(), any())).thenThrow(new IllegalStateException("down"));

        DashboardSummaryResponse res = service.getSummary(FROM, TO);

        assertEquals(List.of("income"), res.blockErrors());
        assertNull(res.finance().netDeltaPct());
        assertNull(res.finance().netRemainder());
        assertEquals(50.0, res.finance().totalObligation());
        assertNull(res.packageCards().get(0).revenue());
        assertEquals(200, res.customers().totalCustomers());
    }

    @Test
    void withoutRegistrationsOnlyTheirNumbersAreMissing() {
        when(identityAnalyticsClient.getRegistrations(any(), any())).thenThrow(new IllegalStateException("down"));

        DashboardSummaryResponse res = service.getSummary(FROM, TO);

        assertEquals(List.of("registrations"), res.blockErrors());
        assertEquals(200, res.customers().totalCustomers());
    }

    @Test
    void aPeriodInTheDistantPastIsAnsweredAtOnce() {
        LocalDate day = LocalDate.of(-999_999, 1, 1);

        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> service.getSummary(day, day));
    }

    @Test
    void parallelCallsSeeTheCallersRequest() {
        RequestAttributes request = new ServletRequestAttributes(new MockHttpServletRequest());
        RequestContextHolder.setRequestAttributes(request);
        AtomicReference<RequestAttributes> seen = new AtomicReference<>();
        when(siblingClient.fetchHomeGymCounts(TEAM)).thenAnswer(call -> {
            seen.set(RequestContextHolder.getRequestAttributes());
            return List.of();
        });

        service.getSummary(FROM, TO);

        assertSame(request, seen.get());
    }

    @Test
    void planLabelNamesPlansThatAreNotARangeToTheTop() {
        List<PackageCard> plans = List.of(plan(1L, "Bronze"), plan(2L, "Silver"), plan(3L, "Gold"));

        assertEquals("Bronze+", AdminDashboardV2Service.planLabel(Set.of(1L, 2L, 3L), plans));
        assertEquals("Gold", AdminDashboardV2Service.planLabel(Set.of(3L), plans));
        assertEquals("Bronze, Gold", AdminDashboardV2Service.planLabel(Set.of(1L, 3L), plans));
        assertEquals("", AdminDashboardV2Service.planLabel(Set.of(99L), plans));
    }

    private static PackageCard plan(Long id, String name) {
        return new PackageCard(id, name, 10, 0, 2, 0, 33.3, null,
                List.of(new DurationCount(1, 8), new DurationCount(12, 2)));
    }

    private static Registration registration(long userId, LocalDate day) {
        return Registration.newBuilder().setUserId(userId).setDay(day.toString()).build();
    }

    private static PaymentRecord payment(Long userId, LocalDate day) {
        return new PaymentRecord(1L, "o", day.atTime(12, 0), userId, 1L, 1L, "EPOINT", 10, 0, false, false, null, null);
    }
}
