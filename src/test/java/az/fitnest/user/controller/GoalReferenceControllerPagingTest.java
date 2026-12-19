package az.fitnest.user.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import az.fitnest.user.dto.PaginatedResponse;
import az.fitnest.user.dto.response.GoalItemResponse;
import az.fitnest.user.service.GoalReferenceService;
import java.util.List;
import org.junit.jupiter.api.Test;

class GoalReferenceControllerPagingTest {
    private final GoalReferenceService service = mock(GoalReferenceService.class);
    private final GoalReferenceController controller = new GoalReferenceController(service);

    @Test
    void noPageKeepsLegacyListResponse() {
        List<GoalItemResponse> all = List.of();
        when(service.getAllGoals()).thenReturn(all);
        assertSame(all, controller.getAllGoals(null, 20, "ignored").getBody().data());
        verify(service).getAllGoals();
        verifyNoMoreInteractions(service);
    }

    @Test
    void pageReturnsPaginatedResponseWithClampedSize() {
        var resp = PaginatedResponse.<GoalItemResponse>builder().items(List.of()).total(0).page(1).pageSize(100).build();
        when(service.getGoalsPage(1, 100, "saç")).thenReturn(resp);
        assertSame(resp, controller.getAllGoals(0, 5000, "saç").getBody().data());
        assertEquals(100, resp.pageSize());
    }
}
