package az.fitnest.user.client.dashboard;

import az.fitnest.user.client.dashboard.DashboardSources.HomeGymCount;
import az.fitnest.user.client.dashboard.DashboardSources.Income;
import az.fitnest.user.client.dashboard.DashboardSources.Obligations;
import az.fitnest.user.client.dashboard.DashboardSources.QrScans;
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

/**
 * HTTP client to sibling dashboard controllers. Forwards gateway identity headers
 * so {@code @PreAuthorize} on those services still sees the admin caller.
 */
@Component
@Slf4j
public class DashboardSiblingClient {

    private static final String RANGE = "dateFrom={from}&dateTo={to}";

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

    public Income fetchIncomeSummary(LocalDate dateFrom, LocalDate dateTo) {
        return get(paymentDashboardRestClient, "income-summary?" + RANGE, dateFrom, dateTo, Income.class);
    }

    public Obligations fetchGymObligations(LocalDate dateFrom, LocalDate dateTo) {
        return get(catalogDashboardRestClient, "gym-obligations?" + RANGE, dateFrom, dateTo, Obligations.class);
    }

    public TopGyms fetchTopGyms(LocalDate dateFrom, LocalDate dateTo) {
        return get(catalogDashboardRestClient, "top-gyms?limit=50&" + RANGE, dateFrom, dateTo, TopGyms.class);
    }

    /** Gym entries per day, and the scans of the app download QR. */
    public QrScans fetchQrScans(LocalDate dateFrom, LocalDate dateTo) {
        return get(catalogDashboardRestClient, "qr-sparkline?" + RANGE, dateFrom, dateTo, QrScans.class);
    }

    public Subscriptions fetchSubscriptionSummary(LocalDate dateFrom, LocalDate dateTo) {
        return get(orderDashboardRestClient, "subscriptions/summary?" + RANGE, dateFrom, dateTo, Subscriptions.class);
    }

    public List<HomeGymCount> fetchHomeGymCounts() {
        return orderDashboardRestClient.get()
                .uri("/api/v1/admin/dashboard/home-gym-counts")
                .headers(this::copyIdentityHeaders)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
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

    private <T> T get(RestClient client, String resource, LocalDate dateFrom, LocalDate dateTo, Class<T> type) {
        return client.get()
                .uri("/api/v1/admin/dashboard/" + resource, dateFrom, dateTo)
                .headers(this::copyIdentityHeaders)
                .retrieve()
                .body(type);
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
