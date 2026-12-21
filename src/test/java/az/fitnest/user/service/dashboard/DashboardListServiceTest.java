package az.fitnest.user.service.dashboard;

import az.fitnest.user.client.dashboard.DashboardSiblingClient;
import az.fitnest.user.client.dashboard.DashboardSources.CampaignName;
import az.fitnest.user.client.dashboard.DashboardSources.GymEntry;
import az.fitnest.user.client.dashboard.DashboardSources.Income;
import az.fitnest.user.client.dashboard.DashboardSources.PackageCard;
import az.fitnest.user.client.dashboard.DashboardSources.PaymentRecord;
import az.fitnest.user.client.dashboard.DashboardSources.PlanOption;
import az.fitnest.user.client.dashboard.DashboardSources.RefundRecord;
import az.fitnest.user.client.dashboard.DashboardSources.SubscriptionRecord;
import az.fitnest.user.client.dashboard.DashboardSources.Subscriptions;
import az.fitnest.user.dto.dashboard.DashboardPaymentRow;
import az.fitnest.user.dto.dashboard.DashboardRefundRow;
import az.fitnest.user.dto.dashboard.DashboardSubscriptionRow;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import az.fitnest.user.service.CustomerDirectory;
import az.fitnest.user.service.dashboard.DashboardListService.PaymentFilter;
import az.fitnest.user.service.dashboard.DashboardListService.RefundFilter;
import az.fitnest.user.service.dashboard.DashboardPeople.Person;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DashboardListServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.now(ZoneId.of("Asia/Baku"));
    private static final LocalDate FROM = NOW.toLocalDate().minusDays(29);
    private static final LocalDate TO = NOW.toLocalDate();
    private static final Set<Long> TEAM = Set.of(99L);

    private static final PaymentRecord CARD = payment(11, "A", 1, NOW.minusDays(10), "EPOINT", 100, 20, true, false);
    private static final PaymentRecord INSTALMENT = payment(12, "B", 2, NOW.minusDays(3), "ABB_BNPL", 300, 0, false, true);

    @Mock
    private DashboardSiblingClient siblingClient;
    @Mock
    private CustomerDirectory customerDirectory;
    @Mock
    private IdentityAnalyticsGrpcClient identityAnalyticsClient;
    @Mock
    private DashboardPeople people;
    @InjectMocks
    private DashboardListService service;

    @BeforeEach
    void setUp() {
        when(customerDirectory.teamIds()).thenReturn(TEAM);
        when(customerDirectory.notCustomerIds()).thenReturn(TEAM);
        when(people.find(any())).thenReturn(Map.of(
                1L, new Person("Aysel Məmmədova", "0501112233", NOW.minusDays(40)),
                2L, new Person("=Evil", "0552223344", NOW.minusDays(4)),
                50L, new Person("Admin One", "", null)));
        when(siblingClient.fetchPlanOptions()).thenReturn(List.of(new PlanOption(5L, 3L, "Gold", 3)));
        when(siblingClient.fetchPayments(FROM, TO, TEAM)).thenReturn(List.of(CARD, INSTALMENT));
        when(siblingClient.fetchRefunds(FROM, TO, TEAM)).thenReturn(List.of(
                refund(1, 40, "PARTIAL", "SUCCESS", CARD), refund(2, 300, "FULL", "BANK_NEGOTIATION", INSTALMENT)));
        when(siblingClient.fetchSubscriptionsOf(anyList())).thenReturn(List.of(
                subscription(21, 1, NOW.minusDays(10), "EPOINT", "A"), subscription(22, 2, NOW.minusDays(3), null, null)));
        when(siblingClient.fetchEntriesOf(anyList())).thenReturn(List.of(
                new GymEntry(1L, NOW.minusDays(8), 4.5), new GymEntry(1L, NOW.minusHours(1), 4.5),
                new GymEntry(1L, NOW.minusDays(60), 4.5)));
    }

    @Test
    void paymentListAddsUpToTheIncomeCard() {
        when(siblingClient.fetchCampaignNames()).thenReturn(List.of(new CampaignName("c-1", "Həmrəylik kampaniyası")));
        var page = service.payments(FROM, TO, new PaymentFilter(null, null, null, null, null), null, 0, 20);

        var summary = page.summary();
        assertEquals(List.of(2L, 100.0, 40.0, 60.0, 300.0), List.of(summary.count(), summary.paidAmount(),
                summary.refundAmount(), summary.netRevenue(), summary.pendingBnplAmount()));
        // 30 days ending today: the card 10 days ago, the instalment 3 days ago, the refund 2 days ago.
        assertEquals(TO, summary.dateTo());
        assertEquals(30, summary.netSparkline().size());
        assertEquals(1.0, summary.countSparkline().get(19));
        assertEquals(100.0, summary.paidSparkline().get(19));
        assertEquals(300.0, summary.pendingSparkline().get(26));
        assertEquals(0.0, summary.paidSparkline().get(26));
        assertEquals(40.0, summary.refundSparkline().get(27));
        assertEquals(-40.0, summary.netSparkline().get(27));
        assertEquals(60.0, summary.netSparkline().stream().mapToDouble(Double::doubleValue).sum());
        assertEquals(List.of(12L, 11L), page.content().stream().map(DashboardPaymentRow::paymentId).toList());
        DashboardPaymentRow card = page.content().get(1);
        assertEquals("Epoint + FitCoin", card.paymentMethod());
        assertEquals("Kampaniya qiyməti, 20 FitCoin", card.discountNote());
        assertEquals("Gold", card.packageName());
        assertEquals("Həmrəylik kampaniyası", card.campaignName());
        assertEquals(20, card.coinsUsed());
        assertEquals("PAYMENT", card.paymentType());
        assertNull(page.content().get(0).campaignName());
        assertEquals("köçürmə gözlənilir", page.content().get(0).discountNote());
    }

    @Test
    void searchFindsPhonesTypedAnyWayAndAzerbaijaniI() {
        // Stored as 0552223344: international and spaced forms find it too.
        for (String typed : List.of("+994 55 222 33 44", "055 222 33 44", "552223344")) {
            var found = service.payments(FROM, TO, new PaymentFilter(null, null, null, null, typed), null, 0, 20);
            assertEquals(List.of(12L), found.content().stream().map(DashboardPaymentRow::paymentId).toList(), typed);
        }
        assertTrue(DashboardListService.fold("İlkin Işıqlı").contains(DashboardListService.fold("ilkin")));
        assertTrue(DashboardListService.fold("İlkin Işıqlı").contains(DashboardListService.fold("ISIQLI")));
        assertTrue(DashboardListService.fold("Aysel Məmmədova").contains(DashboardListService.fold("MƏMMƏD")));
        assertTrue(DashboardListService.fold("Aysel Məmmədova").contains(DashboardListService.fold("memmedova")));
    }

    @Test
    void platformFilterUsesTheCustomersDevice() {
        when(people.platforms(any())).thenReturn(new java.util.HashMap<>(Map.of(1L, "iOS", 2L, "Android")));
        var ios = service.payments(FROM, TO, new PaymentFilter(null, null, null, "iOS", null), null, 0, 20);
        assertEquals(List.of(11L), ios.content().stream().map(DashboardPaymentRow::paymentId).toList());
        var android = service.payments(FROM, TO, new PaymentFilter(null, null, null, "Android", null), null, 0, 20);
        assertEquals(List.of(12L), android.content().stream().map(DashboardPaymentRow::paymentId).toList());
    }

    @Test
    void paymentFiltersAlsoLimitTheRefunds() {
        var byName = service.payments(FROM, TO, new PaymentFilter(null, null, null, null, "evil"), "amount_asc", 0, 20);
        var byNameSummary = byName.summary();
        assertEquals(List.of(1L, 0.0, 0.0, 0.0, 300.0), List.of(byNameSummary.count(), byNameSummary.paidAmount(),
                byNameSummary.refundAmount(), byNameSummary.netRevenue(), byNameSummary.pendingBnplAmount()));

        var byProvider = service.payments(
                FROM, TO, new PaymentFilter(List.of("EPOINT"), List.of(3L), List.of(3), null, null), null, 5, 20);
        assertEquals(1, byProvider.totalElements());
        assertTrue(byProvider.content().isEmpty());
    }

    @Test
    void exportNeverRunsANameAsAFormula() {
        String csv = service.paymentsCsv(FROM, TO, new PaymentFilter(null, null, null, null, null), null, null);
        String ticked = service.paymentsCsv(FROM, TO, new PaymentFilter(null, null, null, null, null), null, List.of(11L));
        assertEquals(2, ticked.strip().split("\n").length, "header and the one ticked payment");

        assertTrue(csv.contains("\"'=Evil\""), csv);
        assertEquals(4, csv.split("\r\n", -1).length);
    }

    @Test
    void refundRowsShowUsageAndWhatTheGymsKeep() {
        when(siblingClient.fetchIncomeSummary(FROM, TO, TEAM)).thenReturn(
                new Income(60, 0, null, 100, 40, 1, 0, 1, 300, 300, List.of(), List.of(), Map.of()));

        var page = service.refunds(
                FROM, TO, new RefundFilter("SUCCESS", null, null, null, null, false, null), null, 0, 20);

        assertEquals(1, page.totalElements());
        DashboardRefundRow row = page.content().get(0);
        // Refunded two days ago: the visit an hour ago and the one before the subscription do not count.
        assertEquals(new DashboardRefundRow.Usage(8L, 1), row.usageBeforeRefund());
        assertEquals(4.5, row.gymObligationRemaining());
        assertEquals("CONTINUES", row.subscriptionEffect());
        assertEquals("Admin One", row.initiatedBy());
        assertEquals(40.0, page.summary().refundRatePct());
        assertEquals(8.0, page.summary().avgDaysPurchaseToRefund());
        assertEquals(Map.of("SUCCESS", 1L, "BANK_NEGOTIATION", 1L), page.summary().bankStatusCounts());
        assertEquals(4.5, service.obligationFromRefunded(FROM, TO, TEAM));
    }

    @Test
    void anInstalmentRefundWaitsForTheBank() {
        when(siblingClient.fetchIncomeSummary(FROM, TO, TEAM)).thenReturn(
                new Income(60, 0, null, 0, 0, 0, 0, 1, 300, 300, List.of(), List.of(), Map.of()));

        var page = service.refunds(
                FROM, TO, new RefundFilter(null, List.of("FULL"), null, null, null, false, null), null, 0, 20);

        assertEquals("PENDING_CANCEL", page.content().get(0).subscriptionEffect());
        assertEquals(new DashboardRefundRow.Pending(1, 300), page.summary().pending());
        assertEquals(0, page.summary().count());
        assertNull(page.summary().refundRatePct());
    }

    @Test
    void activeListNamesThePaymentBehindEachSubscription() {
        when(siblingClient.fetchActiveSubscriptions(TEAM)).thenReturn(List.of(
                subscription(21, 1, NOW.minusDays(10), "EPOINT", "A"), subscription(22, 2, NOW.minusDays(3), null, null),
                subscription(23, 3, NOW.minusDays(1), null, null)));
        when(siblingClient.fetchPaymentsOf(anyList())).thenReturn(List.of(
                CARD, INSTALMENT, payment(13, "C", 1, NOW.minusDays(200), "BOB", 50, 0, false, false)));
        Subscriptions summary = mock(Subscriptions.class);
        when(summary.packageCards()).thenReturn(List.of(
                new PackageCard(1L, "Bronze", 0, 0, 0, 0, 0, null, List.of()),
                new PackageCard(3L, "Gold", 3, 0, 2, 0, 100, null, List.of())));
        when(siblingClient.fetchSubscriptionSummary(any(), any(), any())).thenReturn(summary);
        when(people.platforms(any())).thenReturn(Map.of(1L, "iOS"));

        var page = service.activeSubscriptions(null, null, null, null, 0, 20);

        assertEquals(List.of(
                new DashboardSubscriptionRow.Tab(null, null, 3, 2),
                new DashboardSubscriptionRow.Tab(1L, "Bronze", 0, 0),
                new DashboardSubscriptionRow.Tab(3L, "Gold", 3, 2)), page.summary().tabs());
        assertEquals(List.of(23L, 22L, 21L),
                page.content().stream().map(DashboardSubscriptionRow::subscriptionId).toList());
        assertNull(page.content().get(0).paymentMethod());
        assertEquals("ABB hissə-hissə", page.content().get(1).paymentMethod());
        DashboardSubscriptionRow first = page.content().get(2);
        assertEquals("Epoint + FitCoin", first.paymentMethod());
        assertEquals(CARD.paidAt(), first.purchasedAt());
        assertEquals("iOS", first.platform());
        assertEquals(2, first.entryCount());
        assertEquals(1, service.activeSubscriptions(3L, List.of("EPOINT"), "0501112233", null, 0, 20).totalElements());
    }

    private static PaymentRecord payment(long id, String orderId, long userId, LocalDateTime paidAt, String provider,
                                         double amount, double coins, boolean campaign, boolean pending) {
        return new PaymentRecord(id, orderId, paidAt, userId, 3L, 5L, provider, amount, coins, campaign, pending,
                campaign ? "c-1" : null, "PAYMENT");
    }

    private static RefundRecord refund(long id, double amount, String type, String status, PaymentRecord payment) {
        LocalDateTime moment = NOW.minusDays(2);
        return new RefundRecord(id, moment, "SUCCESS".equals(status) ? moment : null, amount, type, status, 50L, false, payment);
    }

    private static SubscriptionRecord subscription(
            long id, long userId, LocalDateTime start, String provider, String orderId) {
        return new SubscriptionRecord(
                id, userId, 3L, "Gold", 3, "ACTIVE", start, start.plusMonths(3), null, provider, orderId);
    }
}
