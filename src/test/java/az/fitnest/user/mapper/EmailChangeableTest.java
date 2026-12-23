package az.fitnest.user.mapper;

import az.fitnest.user.dto.response.IdentityUserResponse;
import az.fitnest.user.dto.response.UserProfileV2Response;
import az.fitnest.user.model.entity.UserProfile;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EmailChangeableTest {

    @Test
    void onlyAGoogleOrAppleAccountWithAnEmailIsLocked() {
        assertEquals(false, changeable(true, "a@example.com"));
        assertEquals(true, changeable(true, null));
        assertEquals(true, changeable(false, "a@example.com"));
        assertEquals(true, changeable(null, "a@example.com"));
    }

    private static Boolean changeable(Boolean social, String email) {
        UserProfile profile = new UserProfile();
        profile.setEmail(email);
        var identity = IdentityUserResponse.builder().userId(1L).hasSocialLogin(social).build();
        var me = UserProfileMapper.toUserProfileResponse(identity, profile, null, null, null);
        return UserProfileV2Response.from(me, null, null, null).emailChangeable();
    }
}
