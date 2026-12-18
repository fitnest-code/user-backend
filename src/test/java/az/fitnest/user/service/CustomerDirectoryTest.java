package az.fitnest.user.service;

import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.client.OrderGrpcClient;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
        // 50 is a deleted account whose subscription still runs.
        when(order.getFilteredUserIds(null, null, null, null)).thenReturn(List.of(1L, 11L, 12L, 50L, 99L));
        when(identity.getUserIdsByRoles(argThat(roles -> roles != null && roles.contains("ROLE_ADMIN"))))
                .thenReturn(List.of(98L, 99L));
        CustomerDirectory directory = new CustomerDirectory(identity, order, new ConcurrentMapCacheManager("customer-ids"));

        assertEquals(Set.of(1L, 2L, 11L, 12L), directory.customerIds());
        assertEquals(Set.of(50L, 98L, 99L), directory.notCustomerIds());
    }

    @Test
    void oneLoadIsSharedByEveryCaller() {
        IdentityGrpcClient identity = mock(IdentityGrpcClient.class);
        OrderGrpcClient order = mock(OrderGrpcClient.class);
        when(identity.getUserIdsByRoles(List.of("ROLE_USER"))).thenReturn(List.of(1L));
        when(identity.getUserIdsByRoles(argThat(roles -> roles != null && roles.contains("ROLE_PARTNER")))).thenReturn(List.of());
        when(order.getFilteredUserIds(null, null, null, null)).thenReturn(List.of(1L, 5L));
        CustomerDirectory directory = new CustomerDirectory(identity, order, new ConcurrentMapCacheManager("customer-ids"));

        directory.customerIds();
        directory.customerIds();
        assertEquals(Set.of(5L), directory.notCustomerIds(directory.customerIds()));

        verify(order, times(1)).getFilteredUserIds(null, null, null, null);
        verify(identity, times(1)).getUserIdsByRoles(List.of("ROLE_USER"));
    }
}
