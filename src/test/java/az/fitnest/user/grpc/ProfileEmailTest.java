package az.fitnest.user.grpc;

import az.fitnest.user.model.entity.UserProfile;
import az.fitnest.user.repository.UserProfileRepository;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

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
}
