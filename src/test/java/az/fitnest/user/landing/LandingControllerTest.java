package az.fitnest.user.landing;

import az.fitnest.storage.grpc.DownloadFileResponse;
import az.fitnest.user.client.StorageGrpcClient;
import az.fitnest.user.model.entity.GoalReference;
import az.fitnest.user.model.entity.Translation;
import az.fitnest.user.repository.GoalReferenceRepository;
import az.fitnest.user.repository.TranslationRepository;
import com.google.protobuf.ByteString;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LandingControllerTest {

    private final GoalReferenceRepository goals = mock(GoalReferenceRepository.class);
    private final TranslationRepository translations = mock(TranslationRepository.class);
    private final StorageGrpcClient storage = mock(StorageGrpcClient.class);
    private final LandingController controller =
            new LandingController(new LandingCache(), goals, translations, storage);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void oneGoal() {
        when(goals.findAllByOrderByGoalCodeAsc()).thenReturn(List.of(
                new GoalReference("FIT", "/api/v1/goals/images/55", "Formada qal", "Alt yazı")));
        when(translations.findByEntityType("GoalReference")).thenReturn(List.of(
                new Translation(1L, "GoalReference", "FIT", "EN", "title", "Stay fit")));
    }

    @Test
    void translatesAndFallsBackToAzerbaijani() {
        LandingGoals.Goal goal = controller.goals("en").getBody().items().getFirst();
        assertEquals(new LandingGoals.Goal("FIT", "Stay fit", "Alt yazı", "/landing/v1/goals/images/55"), goal);
        assertEquals("Formada qal", controller.goals("xx").getBody().items().getFirst().title());
    }

    @Test
    void servesOnlyPicturesOfGoals() {
        controller.image("56", response);
        assertEquals(404, response.getStatus());
        verify(storage, never()).downloadFile(any(), any());

        stored(part("\u0089PNG"), part("rest"));
        MockHttpServletResponse picture = new MockHttpServletResponse();
        controller.image("55", picture);
        assertEquals(200, picture.getStatus());
        assertEquals("image/png", picture.getContentType());
        assertEquals(8, picture.getContentAsByteArray().length);
    }

    @Test
    void aBrokenDownloadIsNeverACompleteAnswer() {
        stored(part("\u0089PNG"), DownloadFileResponse.getDefaultInstance());
        assertThrows(IllegalStateException.class, () -> controller.image("55", response));
    }

    private void stored(DownloadFileResponse... parts) {
        doAnswer(call -> {
            Consumer<DownloadFileResponse> reader = call.getArgument(1);
            List.of(parts).forEach(reader);
            return null;
        }).when(storage).downloadFile(eq("55"), any());
    }

    private static DownloadFileResponse part(String content) {
        return DownloadFileResponse.newBuilder()
                .setFileData(ByteString.copyFrom(content, StandardCharsets.ISO_8859_1)).build();
    }
}
