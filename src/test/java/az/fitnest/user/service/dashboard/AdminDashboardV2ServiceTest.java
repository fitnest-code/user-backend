package az.fitnest.user.service.dashboard;

import az.fitnest.identity.grpc.CustomerGrowthResponse;
import az.fitnest.identity.grpc.GrowthPoint;
import az.fitnest.user.client.dashboard.DashboardSiblingClient;
import az.fitnest.user.client.dashboard.DashboardSources.AppQrScans;
import az.fitnest.user.client.dashboard.DashboardSources.GymObligation;
import az.fitnest.user.client.dashboard.DashboardSources.HomeGymCount;
import az.fitnest.user.client.dashboard.DashboardSources.Income;
import az.fitnest.user.client.dashboard.DashboardSources.Obligations;
import az.fitnest.user.client.dashboard.DashboardSources.PackageCard;
import az.fitnest.user.client.dashboard.DashboardSources.QrScans;
import az.fitnest.user.client.dashboard.DashboardSources.Subscriptions;
import az.fitnest.user.client.dashboard.DashboardSources.TopGym;
import az.fitnest.user.client.dashboard.DashboardSources.TopGyms;
import az.fitnest.user.dto.dashboard.DashboardSummaryResponse;
import az.fitnest.user.dto.response.UserStatisticsResponse;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import az.fitnest.user.service.AdminUserService;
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

    @Mock
    private DashboardSiblingClient siblingClient;
    @Mock
    private AdminUserService adminUserService;
    @Mock
    private IdentityAnalyticsGrpcClient identityAnalyticsClient;
    @InjectMocks
    private AdminDashboardV2Service service;

    @BeforeEach
    void allSourcesAnswer() {
        when(siblingClient.fetchIncomeSummary(FROM, TO)).thenReturn(
                new Income(200, 100, 100.0, 10, 40, List.of(50.0, 150.0), Map.of(1L, 120.0)));
        when(siblingClient.fetchGymObligations(FROM, TO)).thenReturn(new Obligations(50, 40, 25.0, List.of(
                new GymObligation(1L, "A", 5, 20), new GymObligation(2L, "B", 4, 15), new GymObligation(3L, "C", 3, 8),
                new GymObligation(4L, "D", 2, 5), new GymObligation(5L, "E", 1, 2)), List.of(20.0, 30.0)));
        when(siblingClient.fetchSubscriptionSummary(FROM, TO)).thenReturn(new Subscriptions(
                30, 10, 3, 2, 7, 50.0, List.of(1.0, 2.0),
                10L, List.of(25.0, 30.0), 5, List.of(6.0, 10.0), -1, List.of(3.0, 0.0), 1, List.of(0.0, 2.0),
                List.of(plan(1L, "Bronze"), plan(2L, "Silver"), plan(3L, "Gold"))));
        when(siblingClient.fetchTopGyms(FROM, TO)).thenReturn(new TopGyms(List.of(
                new TopGym(1L, "A", "Fitness", Set.of(2L, 3L), 5, 4, 20, null))));
        when(siblingClient.fetchQrScans(FROM, TO)).thenReturn(new QrScans(15, 5.0, List.of(7.0, 8.0),
                new AppQrScans(812, 5, null, List.of(5.0)), new AppQrScans(90, 1, null, List.of(1.0))));
        when(siblingClient.fetchHomeGymCounts()).thenReturn(List.of(new HomeGymCount(1L, 9)));
        UserStatisticsResponse stats = mock(UserStatisticsResponse.class);
        when(stats.totalUsers()).thenReturn(200L);
        when(stats.activeOrFrozenSubscriptions()).thenReturn(40L);
        when(adminUserService.getUserStatistics()).thenReturn(stats);
        when(identityAnalyticsClient.getDailyCustomerGrowth(any(), any())).thenReturn(
                growth(point(FROM.minusDays(1).toString(), 20), point(FROM.toString(), 10), point(TO.toString(), 30), point(TODAY.toString(), 5)));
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
        assertEquals(150.0, finance.netBalance());
        assertEquals(150.0, finance.netDeltaPct());
        assertEquals(75.0, finance.marginPct());
        assertEquals(List.of(30.0, 120.0), finance.netSparkline());
        assertEquals(4, finance.obligationGyms().size());
        assertEquals(9, finance.obligationGyms().get(0).primaryGymSelectors());
    }

    @Test
    void customersAreCountedBackFromToday() {
        var customers = service.getSummary(FROM, TO).customers();

        assertEquals(40, customers.newRegistrations());
        assertEquals(100.0, customers.newDeltaPct());
        assertEquals(List.of(10.0, 30.0), customers.newSparkline());
        assertEquals(40, customers.activeCustomers());
        assertEquals(60.0, customers.activeDeltaPct());
        assertEquals(40 * 100.0 / 155, customers.totalDeltaPct());
        assertEquals(List.of(165.0, 195.0), customers.totalSparkline());
        assertEquals(20.0, customers.conversionPct());
        // Before the period 20 active + 5 frozen of 155 customers: 16.1 %.
        assertEquals(3.9, customers.conversionDeltaPp());
    }

    @Test
    void plansCarryTheirIncomeAndGymsTheirPlans() {
        DashboardSummaryResponse res = service.getSummary(FROM, TO);

        assertEquals(120.0, res.packageCards().get(0).revenue());
        assertEquals(0.0, res.packageCards().get(1).revenue());
        assertEquals("Silver+", res.topGyms().get(0).packages());
        assertEquals(9, res.topGyms().get(0).primaryGymSelectors());
        assertEquals(3, res.subscriptions().startedInPeriod());
        assertTrue(res.blockErrors().isEmpty());
    }

    @Test
    void aFailedSourceOnlyCostsItsOwnNumbers() {
        when(siblingClient.fetchIncomeSummary(any(), any())).thenThrow(new IllegalStateException("down"));

        DashboardSummaryResponse res = service.getSummary(FROM, TO);

        assertEquals(List.of("income"), res.blockErrors());
        assertNull(res.finance().netDeltaPct());
        assertEquals(50.0, res.finance().totalObligation());
        assertNull(res.packageCards().get(0).revenue());
        assertEquals(200, res.customers().totalCustomers());
    }

    @Test
    void anIdentityThatIgnoresTheRangeFailsTheBlock() {
        when(identityAnalyticsClient.getDailyCustomerGrowth(any(), any())).thenReturn(growth(point("Mon", 3)));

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
        when(siblingClient.fetchHomeGymCounts()).thenAnswer(call -> {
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
        return new PackageCard(id, name, 10, 0, 0, 0, 33.3, null, List.of());
    }

    private static CustomerGrowthResponse growth(GrowthPoint... points) {
        return CustomerGrowthResponse.newBuilder().addAllDataPoints(List.of(points)).build();
    }

    private static GrowthPoint point(String label, long count) {
        return GrowthPoint.newBuilder().setPeriodLabel(label).setNewCustomers(count).build();
    }
}
