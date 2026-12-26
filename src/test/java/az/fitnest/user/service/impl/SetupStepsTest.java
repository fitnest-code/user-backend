package az.fitnest.user.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import az.fitnest.user.client.CachedIdentityGrpcClient;
import az.fitnest.user.dto.request.UpdateBodyRequest;
import az.fitnest.user.dto.request.UpdateGoalsRequest;
import az.fitnest.user.dto.response.IdentityUserResponse;
import az.fitnest.user.model.entity.GoalReference;
import az.fitnest.user.model.entity.UserProfile;
import az.fitnest.user.model.enums.Gender;
import az.fitnest.user.repository.GoalReferenceRepository;
import az.fitnest.user.repository.UserProfileRepository;
import az.fitnest.user.util.UserContext;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

/** Android fills the profile through these two calls and only then completes the setup. */
@ExtendWith(MockitoExtension.class)
class SetupStepsTest {
    @Mock CachedIdentityGrpcClient identity;
    @Mock UserProfileRepository profiles;
    @Mock GoalReferenceRepository goals;
    @InjectMocks UserProfileServiceImpl service;

    @Test
    void bodyAndGoalAreSavedBeforeTheSetupIsFinished() {
        var profile = new UserProfile();
        var unfinished = Mockito.mock(IdentityUserResponse.class);
        lenient().when(unfinished.setupRequired()).thenReturn(true);
        lenient().when(identity.getUserById(any())).thenReturn(unfinished);
        when(profiles.findById(7L)).thenReturn(Optional.of(profile));
        when(goals.findById("LOSE_WEIGHT")).thenReturn(Optional.of(new GoalReference()));

        try (var user = Mockito.mockStatic(UserContext.class)) {
            user.when(UserContext::getCurrentUserId).thenReturn(7L);
            service.updateBody(new UpdateBodyRequest(170, 50.0, Gender.MALE, null));
            service.updateGoal(new UpdateGoalsRequest("LOSE_WEIGHT"));
        }

        assertEquals(170.0, profile.getHeightCm());
        assertEquals("LOSE_WEIGHT", profile.getGoalCode());
    }
}
