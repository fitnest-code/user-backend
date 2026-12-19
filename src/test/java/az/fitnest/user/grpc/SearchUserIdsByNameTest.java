package az.fitnest.user.grpc;

import az.fitnest.user.repository.UserProfileRepository;
import az.fitnest.user.util.NameFold;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SearchUserIdsByNameTest {
    @Test
    void foldsEscapesAndCapsLimit() {
        assertEquals("ismayil", NameFold.fold("İsmayıl"));
        assertEquals("a\\%b", NameFold.escapeLike("a%b"));
        var repo = mock(UserProfileRepository.class);
        when(repo.searchIdsByFoldedName("ismayil", 500)).thenReturn(List.of(7L));
        var svc = new UserServiceImpl();
        ReflectionTestUtils.setField(svc, "userProfileRepository", repo);
        @SuppressWarnings("unchecked") StreamObserver<SearchUserIdsByNameResponse> obs = mock(StreamObserver.class);
        svc.searchUserIdsByName(SearchUserIdsByNameRequest.newBuilder().setQuery("  İSMAYIL ").setLimit(99999).build(), obs);
        verify(obs).onNext(SearchUserIdsByNameResponse.newBuilder().addUserIds(7L).build());
        verify(obs).onCompleted();
    }

    @Test
    void blankQueryReturnsEmptyWithoutQuerying() {
        var repo = mock(UserProfileRepository.class);
        var svc = new UserServiceImpl();
        ReflectionTestUtils.setField(svc, "userProfileRepository", repo);
        @SuppressWarnings("unchecked") StreamObserver<SearchUserIdsByNameResponse> obs = mock(StreamObserver.class);
        svc.searchUserIdsByName(SearchUserIdsByNameRequest.newBuilder().setQuery("  ").build(), obs);
        verifyNoInteractions(repo);
        verify(obs).onNext(SearchUserIdsByNameResponse.getDefaultInstance());
    }

    @Test
    void oneCharQueryReturnsEmptyWithoutQuerying() {
        var repo = mock(UserProfileRepository.class);
        var svc = new UserServiceImpl();
        ReflectionTestUtils.setField(svc, "userProfileRepository", repo);
        @SuppressWarnings("unchecked") StreamObserver<SearchUserIdsByNameResponse> obs = mock(StreamObserver.class);
        svc.searchUserIdsByName(SearchUserIdsByNameRequest.newBuilder().setQuery(" a ").build(), obs);
        verifyNoInteractions(repo);
        verify(obs).onNext(SearchUserIdsByNameResponse.getDefaultInstance());
    }
}
