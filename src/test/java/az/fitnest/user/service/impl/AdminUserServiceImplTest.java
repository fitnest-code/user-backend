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
    @Mock az.fitnest.user.service.UserSearch userSearch;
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

    @Test
    void nameSortKeepsCustomersWithoutAProfileSoTheTotalMatches() {
        when(customerDirectory.customerIds()).thenReturn(new HashSet<>(List.of(1L, 2L, 3L)));
        when(userProfileRepository.findNamesByUserIds(any())).thenReturn(List.of(name(2L, "Aysel")));
        when(userProfileRepository.findAllByUserIdIn(any(), any())).thenReturn(new PageImpl<>(List.of()));
        List<String> roles = List.of(CustomerDirectory.CUSTOMER_ROLE);

        var byName = service.getAllUsers(PageRequest.of(0, 10), null, null, null, "name_asc", null, roles, null, null);
        var byId = service.getAllUsers(PageRequest.of(0, 10), null, null, null, "newest", null, roles, null, null);

        assertThat(byName.total()).isEqualTo(byId.total()).isEqualTo(3);
        assertThat(byName.items()).extracting(AdminUserResponse::id).startsWith(2L); // named first, the others last
    }

    @Test
    void pendingRegistrationFilterListsOnlyThoseCustomersWithoutAskingOrder() {
        when(customerDirectory.customerIds()).thenReturn(new HashSet<>(List.of(1L, 2L, 3L)));
        when(customerDirectory.pendingRegistrationIds()).thenReturn(new HashSet<>(List.of(2L)));
        when(userProfileRepository.findAllByUserIdIn(any(), any())).thenReturn(new PageImpl<>(List.of()));

        var page = service.getAllUsers(PageRequest.of(0, 10), null, null, "PENDING_REGISTRATION", null, null,
                List.of(CustomerDirectory.CUSTOMER_ROLE), null, null);

        assertThat(page.items()).extracting(AdminUserResponse::id).containsExactly(2L);
        org.mockito.Mockito.verify(orderGrpcClient, org.mockito.Mockito.never()).getFilteredUserIds(any(), any(), any(), any());
    }

    @Test
    void hugePageReturnsEmptyPageInsteadOfThrowing() {
        when(customerDirectory.customerIds()).thenReturn(new HashSet<>(List.of(1L, 2L, 3L)));
        when(userProfileRepository.findNamesByUserIds(any())).thenReturn(List.of(name(2L, "Aysel")));
        List<String> roles = List.of(CustomerDirectory.CUSTOMER_ROLE);
        var huge = PageRequest.of(21_474_837, 100); // offset overflows int

        var byId = service.getAllUsers(huge, null, null, null, "newest", null, roles, null, null);
        var byName = service.getAllUsers(huge, null, null, null, "name_asc", null, roles, null, null);

        assertThat(byId.items()).isEmpty();
        assertThat(byId.total()).isEqualTo(3);
        assertThat(byName.items()).isEmpty();
        assertThat(byName.total()).isEqualTo(3);
    }

    @Test
    void likeSearchEscapesWildcardsAndBackslash() {
        assertThat(AdminUserServiceImpl.escapeLike("50%_off\\")).isEqualTo("50\\%\\_off\\\\");
    }

    private static UserProfileRepository.UserIdNameProjection name(Long id, String first) {
        return new UserProfileRepository.UserIdNameProjection() {
            public Long getUserId() { return id; }
            public String getFirstName() { return first; }
            public String getLastName() { return null; }
        };
    }
}
