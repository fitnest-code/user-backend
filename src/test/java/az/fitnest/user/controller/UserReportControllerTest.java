package az.fitnest.user.controller;

import az.fitnest.identity.grpc.Registration;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import az.fitnest.user.service.CustomerDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserReportControllerTest {

    @Mock IdentityAnalyticsGrpcClient identityClient;
    @Mock CustomerDirectory customerDirectory;
    @InjectMocks UserReportController controller;

    @Test
    void dateRangeCountsOnlyCustomerRegistrationsInThatRange() {
        when(customerDirectory.customerIds()).thenReturn(Set.of(1L, 2L));
        when(identityClient.getRegistrations(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10)))
                .thenReturn(List.of(reg(1L), reg(2L), reg(3L)));
        var body = controller.getUserReport(LocalDateTime.of(2026, 12, 1, 0, 0), LocalDateTime.of(2026, 12, 10, 23, 59)).getBody();
        assertEquals(2, body.newRegistrations());
    }

    private static Registration reg(long id) {
        return Registration.newBuilder().setUserId(id).setDay("2026-12-05").build();
    }
}
