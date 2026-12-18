package az.fitnest.user.service.impl;

import az.fitnest.user.dto.response.AdminUserResponse;
import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.model.entity.UserProfile;
import az.fitnest.user.repository.UserProfileRepository;
import az.fitnest.user.client.OrderGrpcClient;
import az.fitnest.user.client.PaymentCoinGrpcClient;
import az.fitnest.user.service.impl.CatalogGrpcClient;
import az.fitnest.user.service.CustomerDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceImplTest {

    @Mock UserProfileRepository userProfileRepository;
    @Mock IdentityGrpcClient identityGrpcClient;
    @Mock CustomerDirectory customerDirectory;
    @Mock OrderGrpcClient orderGrpcClient;
    @Mock PaymentCoinGrpcClient paymentCoinGrpcClient;
    @Mock CatalogGrpcClient catalogGrpcClient;
    @InjectMocks AdminUserServiceImpl service;

    @Test
    void customerWithoutProfileKeepsTheirRow() {
        when(customerDirectory.customerIds()).thenReturn(new HashSet<>(List.of(1L, 2L, 3L)));
        when(userProfileRepository.findAllByUserIdIn(any(), any()))
                .thenReturn(new PageImpl<>(List.of(UserProfile.builder().userId(2L).firstName("Aysel").build())));

        var page = service.getAllUsers(PageRequest.of(0, 10), null, null, null, null, null,
                List.of(CustomerDirectory.CUSTOMER_ROLE), null, null);

        assertThat(page.items()).extracting(AdminUserResponse::id).containsExactly(3L, 2L, 1L);
    }
}
