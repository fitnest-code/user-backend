package az.fitnest.user.service.admin;

import az.fitnest.order.grpc.admin.CustomerPlan;
import az.fitnest.order.grpc.admin.PlanState;
import az.fitnest.user.client.AdminCustomerPlanClient;
import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.grpc.UserResponse;
import az.fitnest.user.model.entity.UserProfile;
import az.fitnest.user.service.AdminUserService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminCustomerListServiceTest {

    private final IdentityGrpcClient identity = mock(IdentityGrpcClient.class);
    private final AdminCustomerPlanClient plans = mock(AdminCustomerPlanClient.class);
    private final AdminCustomerListService service = new AdminCustomerListService(mock(AdminUserService.class), identity, plans);

    @Test
    void onePageCostsOneIdentityAndOnePlanCall() {
        List<UserProfile> page = List.of(
                UserProfile.builder().userId(1L).firstName("Aysel").lastName("Quliyeva").build(),
                UserProfile.builder().userId(2L).build());
        when(identity.getUsersByIds(List.of(1L, 2L))).thenReturn(List.of(
                UserResponse.newBuilder().setUserId(1).setMobile("+994555000101").setStatus("ACTIVE").build()));
        when(plans.plansOf(List.of(1L, 2L))).thenReturn(Map.of(1L, CustomerPlan.newBuilder()
                .setPackageId(2).setPackageName("Silver").setDurationMonths(3).setState(PlanState.PLAN_STATE_FROZEN).build()));

        var rows = service.rows(page);

        assertThat(rows).hasSize(2);
        var withPlan = rows.get(0);
        assertThat(withPlan.fullName()).isEqualTo("Aysel Quliyeva");
        assertThat(withPlan.phoneNumber()).isEqualTo("+994555000101");
        assertThat(withPlan.subscriptionStatus()).isEqualTo("FROZEN");
        assertThat(withPlan.packageId()).isEqualTo(2L);
        assertThat(withPlan.durationMonths()).isEqualTo(3);
        var bare = rows.get(1);
        assertThat(bare.id()).isEqualTo(2L);
        assertThat(bare.fullName()).isNull();
        assertThat(bare.subscriptionStatus()).isNull();
        assertThat(bare.packageId()).isNull();
        verify(identity, times(1)).getUsersByIds(any());
        verify(plans, times(1)).plansOf(any());
    }

    @Test
    void aFailedPlanLookupFailsThePageInsteadOfShowingNoPlan() {
        when(identity.getUsersByIds(any())).thenReturn(List.of());
        when(plans.plansOf(any())).thenThrow(new RuntimeException("order down"));

        assertThatThrownBy(() -> service.rows(List.of(UserProfile.builder().userId(1L).build())))
                .isInstanceOf(RuntimeException.class).hasMessage("order down");
    }

    @Test
    void aFailedIdentityLookupSurfacesItsOwnError() {
        when(plans.plansOf(any())).thenReturn(Map.of());
        when(identity.getUsersByIds(any())).thenThrow(new io.grpc.StatusRuntimeException(io.grpc.Status.UNAVAILABLE));

        assertThatThrownBy(() -> service.rows(List.of(UserProfile.builder().userId(1L).build())))
                .isInstanceOf(io.grpc.StatusRuntimeException.class);
    }

    @Test
    void emptyPageMakesNoCalls() {
        assertThat(service.rows(List.of())).isEmpty();
        verifyNoInteractions(identity, plans);
    }
}
