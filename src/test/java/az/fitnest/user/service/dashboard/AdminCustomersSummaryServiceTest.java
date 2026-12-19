package az.fitnest.user.service.dashboard;

import az.fitnest.identity.grpc.Registration;
import az.fitnest.user.client.dashboard.DashboardSiblingClient;
import az.fitnest.user.client.dashboard.DashboardSources.Subscriptions;
import az.fitnest.user.dto.admin.CustomersSummaryResponse;
import az.fitnest.user.dto.response.UserStatisticsResponse;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import az.fitnest.user.service.AdminUserService;
import az.fitnest.user.service.CustomerDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminCustomersSummaryServiceTest {

    @Mock AdminUserService adminUserService;
    @Mock DashboardSiblingClient siblingClient;
    @Mock IdentityAnalyticsGrpcClient identityAnalyticsClient;
    @Mock CustomerDirectory customerDirectory;
    @InjectMocks AdminCustomersSummaryService service;

    private static final UserStatisticsResponse STATS = new UserStatisticsResponse(176, 2, 22, 47, 3, 50);

    @Test
    void countsAndTrendLinesForTheLastThirtyDays() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Baku"));
        when(adminUserService.getUserStatistics()).thenReturn(STATS);
        when(customerDirectory.customerIds()).thenReturn(Set.of(1L, 2L));
        when(customerDirectory.notCustomerIds(Set.of(1L, 2L))).thenReturn(Set.of(99L));
        when(customerDirectory.pendingRegistrationIds()).thenReturn(Set.of(2L));
        List<Double> active = Collections.nCopies(30, 47.0);
        when(siblingClient.fetchSubscriptionSummary(today.minusDays(29), today, Set.of(99L))).thenReturn(
                new Subscriptions(47, 3, 5, 1, 2, null, List.of(), null, active, 0, List.of(3.0), 0, List.of(5.0),
                        0, List.of(), List.of(), List.of(2.0)));
        // Two customers registered today, one of them from the team (not counted).
        when(identityAnalyticsClient.getRegistrations(today.minusDays(29), today)).thenReturn(List.of(
                Registration.newBuilder().setUserId(1L).setDay(today.toString()).build(),
                Registration.newBuilder().setUserId(99L).setDay(today.toString()).build()));

        CustomersSummaryResponse res = service.getSummary();

        assertEquals(176, res.total());
        assertEquals(2, res.last7Days());
        assertEquals(22, res.finished());
        assertEquals(47, res.active());
        assertEquals(3, res.frozen());
        assertEquals(1, res.pendingRegistration());
        assertEquals(30, res.trends().total().size());
        assertEquals(176.0, res.trends().total().get(29));
        assertEquals(175.0, res.trends().total().get(28));
        assertEquals(active, res.trends().active());
        assertEquals(List.of(2.0), res.trends().last7Days());
        assertEquals(List.of(5.0), res.trends().finished());
        assertEquals(today.minusDays(29).toString(), res.dateFrom());
    }

    @Test
    void aFailedTrendSourceLeavesOnlyItsLinesEmpty() {
        when(adminUserService.getUserStatistics()).thenReturn(STATS);
        when(siblingClient.fetchSubscriptionSummary(any(), any(), any())).thenThrow(new IllegalStateException("down"));
        when(identityAnalyticsClient.getRegistrations(any(), any())).thenReturn(List.of());
        when(customerDirectory.customerIds()).thenReturn(Set.of());

        CustomersSummaryResponse res = service.getSummary();

        assertEquals(47, res.active());
        assertTrue(res.trends().active().isEmpty());
        assertTrue(res.trends().last7Days().isEmpty());
        assertEquals(30, res.trends().total().size());
    }

    @Test
    void failedCountsFailTheRequest() {
        when(adminUserService.getUserStatistics()).thenThrow(new IllegalStateException("down"));
        assertThrows(IllegalStateException.class, service::getSummary);
    }
}
