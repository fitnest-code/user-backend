package az.fitnest.user.service;

import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.repository.UserProfileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserSearchTest {

    @Mock UserProfileRepository userProfileRepository;
    @Mock IdentityGrpcClient identityGrpcClient;
    @InjectMocks UserSearch userSearch;

    @Test
    void combinesNumericIdProfileAndMobileMatches() {
        when(userProfileRepository.searchIdsByQuery("5551", 5551L)).thenReturn(List.of(7L));
        when(identityGrpcClient.searchUserIdsByMobile("5551")).thenReturn(List.of(9L));
        assertEquals(Set.of(5551L, 7L, 9L), userSearch.matchIds(" 5551 ", false));
    }

    @Test
    void textOnlyQuerySkipsMobileLookup() {
        when(userProfileRepository.searchIdsByQuery("ali", null)).thenReturn(List.of(3L));
        assertEquals(Set.of(3L), userSearch.matchIds("ali", false));
        verify(identityGrpcClient, never()).searchUserIdsByMobile(any());
    }

    @Test
    void mobileFailureIsStrictForAdminAndTolerantForInternal() {
        when(userProfileRepository.searchIdsByQuery("12", 12L)).thenReturn(List.of());
        when(identityGrpcClient.searchUserIdsByMobile("12")).thenThrow(new RuntimeException("down"));
        assertThrows(RuntimeException.class, () -> userSearch.matchIds("12", false));
        assertEquals(Set.of(12L), userSearch.matchIds("12", true));
    }
}
