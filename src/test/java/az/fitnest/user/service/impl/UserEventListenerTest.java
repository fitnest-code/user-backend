package az.fitnest.user.service.impl;

import az.fitnest.user.repository.RecentSearchRepository;
import az.fitnest.user.repository.UserLocationRepository;
import az.fitnest.user.repository.UserProfileRepository;
import az.fitnest.user.service.AdminUserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;

import java.util.Map;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class UserEventListenerTest {

    @Mock CacheManager cacheManager;
    @Mock AdminUserService adminUserService;
    @Mock UserProfileRepository userProfileRepository;
    @Mock UserLocationRepository userLocationRepository;
    @Mock RecentSearchRepository recentSearchRepository;
    @InjectMocks UserEventListener listener;

    @Test
    void blockDeactivateAndDeleteRefreshTheAdminLists() {
        listener.handleUserEvent(Map.of("eventType", "ACCOUNT_DEACTIVATED", "userId", 7));
        verify(adminUserService).invalidateListCaches();
    }

    @Test
    void profileChangesRefreshTheAdminLists() {
        listener.handleUserEvent(Map.of("eventType", "USER_UPDATED", "userId", "7"));
        verify(adminUserService).invalidateListCaches();
    }

    @Test
    void logoutsLeaveTheCachesAlone() {
        listener.handleUserEvent(Map.of("eventType", "USER_LOGGED_OUT", "userId", 7));
        verify(adminUserService, never()).invalidateListCaches();
    }
}
