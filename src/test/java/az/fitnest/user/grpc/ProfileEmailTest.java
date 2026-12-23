package az.fitnest.user.grpc;

import az.fitnest.user.model.entity.UserProfile;
import az.fitnest.user.repository.UserProfileRepository;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProfileEmailTest {

    @Test
    @SuppressWarnings("unchecked")
    void emailIsSavedInOneForm() {
        var repo = mock(UserProfileRepository.class);
        var service = new UserProfileServiceImpl();
        ReflectionTestUtils.setField(service, "userProfileRepository", repo);

        service.createUserProfile(CreateProfileRequest.newBuilder().setUserId(1).setEmail(" Ali@Gmail.com ").build(),
                mock(StreamObserver.class));

        var saved = ArgumentCaptor.forClass(UserProfile.class);
        verify(repo).save(saved.capture());
        assertEquals("ali@gmail.com", saved.getValue().getEmail());
    }

    /** Whatever the database answers, a look-alike address must not open the account. */
    @Test
    @SuppressWarnings("unchecked")
    void lookAlikeLettersAreAnotherAddress() {
        var repo = mock(UserProfileRepository.class);
        var service = new UserProfileServiceImpl();
        ReflectionTestUtils.setField(service, "userProfileRepository", repo);
        var owner = new UserProfile();
        owner.setUserId(7L);
        owner.setEmail("Kali@gmail.com");
        when(repo.findOldestByNormalizedEmail(any())).thenReturn(Optional.of(owner));

        for (String other : new String[]{"kalı@gmail.com", "\u212Aali@gmail.com"}) {
            StreamObserver<UserProfileDetailsResponse> refused = mock(StreamObserver.class);
            service.getUserByEmail(UserByEmailRequest.newBuilder().setEmail(other).build(), refused);
            verify(refused).onError(any());
        }
        StreamObserver<UserProfileDetailsResponse> found = mock(StreamObserver.class);
        service.getUserByEmail(UserByEmailRequest.newBuilder().setEmail("KALI@gmail.com").build(), found);
        verify(found).onCompleted();
    }
}
