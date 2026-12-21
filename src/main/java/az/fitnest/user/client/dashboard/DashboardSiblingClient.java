package az.fitnest.user.client.dashboard;

import az.fitnest.user.client.dashboard.DashboardSources.CampaignName;
import az.fitnest.user.client.dashboard.DashboardSources.GymEntry;
import az.fitnest.user.client.dashboard.DashboardSources.HomeGymCount;
import az.fitnest.user.client.dashboard.DashboardSources.Income;
import az.fitnest.user.client.dashboard.DashboardSources.Obligations;
import az.fitnest.user.client.dashboard.DashboardSources.PaymentRecord;
import az.fitnest.user.client.dashboard.DashboardSources.PlanOption;
import az.fitnest.user.client.dashboard.DashboardSources.QrScans;
import az.fitnest.user.client.dashboard.DashboardSources.RefundRecord;
import az.fitnest.user.client.dashboard.DashboardSources.SubscriptionRecord;
import az.fitnest.user.client.dashboard.DashboardSources.Subscriptions;
import az.fitnest.user.client.dashboard.DashboardSources.TopGyms;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * HTTP client to sibling dashboard controllers. Forwards gateway identity headers
 * so {@code @PreAuthorize} on those services still sees the admin caller.
 */
@Component
@Slf4j
public class DashboardSiblingClient {

    private static final String BASE = "/api/v1/admin/dashboard/";
    private static final String RANGE = "dateFrom={from}&dateTo={to}&excludedUserIds={ids}";

    private final RestClient paymentDashboardRestClient;
    private final RestClient catalogDashboardRestClient;
    private final RestClient orderDashboardRestClient;

    public DashboardSiblingClient(
            @Qualifier("paymentDashboardRestClient") RestClient paymentDashboardRestClient,
            @Qualifier("catalogDashboardRestClient") RestClient catalogDashboardRestClient,
            @Qualifier("orderDashboardRestClient") RestClient orderDashboardRestClient) {
        this.paymentDashboardRestClient = paymentDashboardRestClient;
        this.catalogDashboardRestClient = catalogDashboardRestClient;
        this.orderDashboardRestClient = orderDashboardRestClient;
    }

    public Income fetchIncomeSummary(LocalDate dateFrom, LocalDate dateTo, Set<Long> excluded) {
        return get(paymentDashboardRestClient, "income-summary?", dateFrom, dateTo, excluded, Income.class);
    }

    public List<PaymentRecord> fetchPayments(LocalDate dateFrom, LocalDate dateTo, Set<Long> excluded) {
        return List.of(get(
                paymentDashboardRestClient, "payment-records?", dateFrom, dateTo, excluded, PaymentRecord[].class));
    }

    public List<PaymentRecord> fetchPaymentsOf(List<Long> userIds) {
        return List.of(post(paymentDashboardRestClient, "payment-records/of-users", userIds, PaymentRecord[].class));
    }

    public List<RefundRecord> fetchRefunds(LocalDate dateFrom, LocalDate dateTo, Set<Long> excluded) {
        return List.of(get(
                paymentDashboardRestClient, "refund-records?", dateFrom, dateTo, excluded, RefundRecord[].class));
    }

    public Obligations fetchGymObligations(LocalDate dateFrom, LocalDate dateTo, Set<Long> excluded) {
        return get(catalogDashboardRestClient, "gym-obligations?", dateFrom, dateTo, excluded, Obligations.class);
    }

    public TopGyms fetchTopGyms(LocalDate dateFrom, LocalDate dateTo, Set<Long> excluded) {
        return get(catalogDashboardRestClient, "top-gyms?limit=50&", dateFrom, dateTo, excluded, TopGyms.class);
    }

    /** Gym entries per day, and the scans of the app download QR. */
    public QrScans fetchQrScans(LocalDate dateFrom, LocalDate dateTo, Set<Long> excluded) {
        return get(catalogDashboardRestClient, "qr-sparkline?", dateFrom, dateTo, excluded, QrScans.class);
    }

    public List<GymEntry> fetchEntriesOf(List<Long> userIds) {
        return List.of(post(catalogDashboardRestClient, "gym-entries/of-users", userIds, GymEntry[].class));
    }

    public Subscriptions fetchSubscriptionSummary(LocalDate dateFrom, LocalDate dateTo, Set<Long> excluded) {
        return get(orderDashboardRestClient, "subscriptions/summary?", dateFrom, dateTo, excluded, Subscriptions.class);
    }

    public List<SubscriptionRecord> fetchActiveSubscriptions(Set<Long> excluded) {
        return List.of(get(orderDashboardRestClient, "subscriptions/active-records?excludedUserIds={ids}",
                SubscriptionRecord[].class, ids(excluded)));
    }

    public List<SubscriptionRecord> fetchSubscriptionsOf(List<Long> userIds) {
        return List.of(post(orderDashboardRestClient, "subscriptions/records/of-users", userIds,
                SubscriptionRecord[].class));
    }

    public List<PlanOption> fetchPlanOptions() {
        return List.of(get(orderDashboardRestClient, "subscriptions/plan-options", PlanOption[].class));
    }

    /** Empty when order-backend cannot answer (or predates this call): the list then says only "Kampaniya". */
    public List<CampaignName> fetchCampaignNames() {
        try {
            return List.of(get(orderDashboardRestClient, "pricing-campaigns/names", CampaignName[].class));
        } catch (Exception e) {
            log.warn("Dashboard campaign names call failed: {}", e.getMessage());
            return List.of();
        }
    }

    public List<HomeGymCount> fetchHomeGymCounts(Set<Long> excluded) {
        return List.of(get(orderDashboardRestClient, "home-gym-counts?excludedUserIds={ids}",
                HomeGymCount[].class, ids(excluded)));
    }

    public List<Map<String, Object>> fetchPurchaseDates(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        try {
            List<Map<String, Object>> body = orderDashboardRestClient.get()
                    .uri(uriBuilder -> {
                        var b = uriBuilder.path("/api/v1/admin/dashboard/subscriptions/purchase-dates");
                        for (Long id : userIds) {
                            b = b.queryParam("userIds", id);
                        }
                        return b.build();
                    })
                    .headers(this::copyIdentityHeaders)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return body != null ? body : List.of();
        } catch (Exception e) {
            log.warn("Dashboard purchase-dates call failed: {}", e.getMessage());
            return List.of();
        }
    }

    private <T> T get(RestClient client, String resource, LocalDate dateFrom, LocalDate dateTo, Set<Long> excluded,
                      Class<T> type) {
        return get(client, resource + RANGE, type, dateFrom, dateTo, ids(excluded));
    }

    private <T> T get(RestClient client, String resource, Class<T> type, Object... variables) {
        return client.get()
                .uri(BASE + resource, variables)
                .headers(this::copyIdentityHeaders)
                .retrieve()
                .body(type);
    }

    private <T> T post(RestClient client, String resource, List<Long> userIds, Class<T> type) {
        return client.post()
                .uri(BASE + resource)
                .headers(this::copyIdentityHeaders)
                .body(userIds)
                .retrieve()
                .body(type);
    }

    /** shortcut: sent in the address, send a body when the team has over a thousand accounts. */
    private static String ids(Set<Long> userIds) {
        return userIds.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private void copyIdentityHeaders(org.springframework.http.HttpHeaders headers) {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return;
        }
        HttpServletRequest request = attrs.getRequest();
        copy(headers, request, "X-User-Id");
        copy(headers, request, "X-Scopes");
        copy(headers, request, "X-User-Roles");
        copy(headers, request, "X-From-Gateway");
        copy(headers, request, "X-Request-Id");
        copy(headers, request, "Accept-Language");
    }

    private static void copy(org.springframework.http.HttpHeaders headers, HttpServletRequest request, String name) {
        String value = request.getHeader(name);
        if (value != null && !value.isBlank()) {
            headers.set(name, value);
        }
    }
}
