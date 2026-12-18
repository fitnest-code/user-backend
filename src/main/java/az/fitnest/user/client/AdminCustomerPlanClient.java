package az.fitnest.user.client;

import az.fitnest.order.grpc.admin.AdminCustomerServiceGrpc;
import az.fitnest.order.grpc.admin.CustomerPlan;
import az.fitnest.order.grpc.admin.GetCustomerPlansRequest;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** order-backend's admin customer call: every customer's plan for a page, in one request. */
@Component
public class AdminCustomerPlanClient {

    @GrpcClient("order-backend")
    private AdminCustomerServiceGrpc.AdminCustomerServiceBlockingStub stub;

    @Value("${grpc.order.deadline-ms:10000}")
    private long deadlineMs;

    public Map<Long, CustomerPlan> plansOf(List<Long> userIds) {
        if (userIds.isEmpty()) return Map.of();
        return stub.withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS)
                .getCustomerPlans(GetCustomerPlansRequest.newBuilder().addAllUserIds(userIds).build())
                .getPlansMap();
    }
}
