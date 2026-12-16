package az.fitnest.user.service;

import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.client.OrderGrpcClient;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomerDirectoryTest {

    @Test
    void aPartnerIsACustomerOnlyWithASubscription() {
        IdentityGrpcClient identity = mock(IdentityGrpcClient.class);
        OrderGrpcClient order = mock(OrderGrpcClient.class);
        // 1 and 2 are customers; partners 10, 11 and 12, of which identity lists 10 and 11 for using the app.
        when(identity.getUserIdsByRoles(List.of("ROLE_USER"))).thenReturn(List.of(1L, 2L, 10L, 11L));
        when(identity.getUserIdsByRoles(argThat(roles -> roles != null && roles.contains("ROLE_PARTNER"))))
                .thenReturn(List.of(10L, 11L, 12L));
        // 99 is an admin with a subscription.
        when(order.getFilteredUserIds(null, null, null, null)).thenReturn(List.of(1L, 11L, 12L, 99L));

        assertEquals(Set.of(1L, 2L, 11L, 12L), new CustomerDirectory(identity, order).customerIds());
    }
}
