package az.fitnest.user.grpc;

import az.fitnest.identity.grpc.ActiveUsersKpiResponse;
import az.fitnest.identity.grpc.CustomerGrowthResponse;
import az.fitnest.identity.grpc.GetActiveUsersKpiRequest;
import az.fitnest.identity.grpc.GetCustomerGrowthRequest;
import az.fitnest.identity.grpc.GetRegistrationsRequest;
import az.fitnest.identity.grpc.IdentityAnalyticsServiceGrpc;
import az.fitnest.identity.grpc.Registration;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class IdentityAnalyticsGrpcClient {

    @GrpcClient("identity-backend")
    private IdentityAnalyticsServiceGrpc.IdentityAnalyticsServiceBlockingStub stub;

    public ActiveUsersKpiResponse getActiveUsersKpi() {
        return stub.getActiveUsersKpi(
                GetActiveUsersKpiRequest.newBuilder().build()
        );
    }

    public CustomerGrowthResponse getCustomerGrowth(String period) {
        return stub.getCustomerGrowth(
                GetCustomerGrowthRequest.newBuilder()
                        .setPeriod(period)
                        .build()
        );
    }

    /** Customer and partner accounts registered on these Baku days, both inclusive; deleted and blocked ones are out. */
    public List<Registration> getRegistrations(LocalDate from, LocalDate to) {
        return stub.withDeadlineAfter(5, TimeUnit.SECONDS).getRegistrations(
                GetRegistrationsRequest.newBuilder()
                        .setDateFrom(from.toString())
                        .setDateTo(to.toString())
                        .build()
        ).getRegistrationsList();
    }
}
