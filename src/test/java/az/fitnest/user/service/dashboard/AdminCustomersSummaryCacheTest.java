package az.fitnest.user.service.dashboard;

import az.fitnest.user.client.dashboard.DashboardSiblingClient;
import az.fitnest.user.client.dashboard.DashboardSources.Subscriptions;
import az.fitnest.user.configuration.CacheConfig;
import az.fitnest.user.dto.response.UserStatisticsResponse;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import az.fitnest.user.service.AdminUserService;
import az.fitnest.user.service.CustomerDirectory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The cards are cached once for all admins, but never when a trend source failed. */
@SpringJUnitConfig({CacheConfig.class, AdminCustomersSummaryService.class})
class AdminCustomersSummaryCacheTest {

    @MockitoBean AdminUserService adminUserService;
    @MockitoBean DashboardSiblingClient siblingClient;
    @MockitoBean IdentityAnalyticsGrpcClient identityAnalyticsClient;
    @MockitoBean CustomerDirectory customerDirectory;
    @Autowired AdminCustomersSummaryService service;
    @Autowired CacheManager cacheManager;

    @BeforeEach
    void setUp() {
        cacheManager.getCache("admin-customers-summary").clear();
        clearInvocations(adminUserService);
        when(adminUserService.getUserStatistics()).thenReturn(new UserStatisticsResponse(176, 2, 22, 47, 3, 50));
        when(customerDirectory.customerIds()).thenReturn(Set.of(1L));
        when(customerDirectory.notCustomerIds(any())).thenReturn(Set.of());
        when(identityAnalyticsClient.getRegistrations(any(), any())).thenReturn(List.of());
    }

    @Test
    void aHealthyAnswerIsServedFromTheCache() {
        when(siblingClient.fetchSubscriptionSummary(any(), any(), any())).thenReturn(
                new Subscriptions(47, 3, 5, 1, 2, null, List.of(), null, Collections.nCopies(30, 47.0), 0, List.of(),
                        0, List.of(), 0, List.of(), List.of(), List.of()));

        service.getSummary();
        service.getSummary();

        verify(adminUserService, times(1)).getUserStatistics();
    }

    @Test
    void anAnswerWithAFailedTrendSourceIsNotCached() {
        when(siblingClient.fetchSubscriptionSummary(any(), any(), any())).thenThrow(new IllegalStateException("down"));

        service.getSummary();
        service.getSummary();

        verify(adminUserService, times(2)).getUserStatistics();
    }
}
