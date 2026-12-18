package az.fitnest.user.service;

import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.client.OrderGrpcClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Who counts as a customer: every ROLE_USER account, and partners once they have had a subscription.
 * The FitNest team never does.
 */
@Component
@RequiredArgsConstructor
public class CustomerDirectory {

    public static final String CUSTOMER_ROLE = "ROLE_USER";

    private static final List<String> PARTNER_ROLES = List.of("ROLE_PARTNER", "ROLE_GYM_ADMIN", "ROLE_GYM_SUPER_ADMIN");
    private static final List<String> TEAM_ROLES = List.of(
            "ROLE_ADMIN", "ROLE_SUPER_ADMIN", "ROLE_OWNER", "ROLE_FITNEST_STAFF", "ROLE_TEST", "ROLE_INTERNAL");

    private final IdentityGrpcClient identityGrpcClient;
    private final OrderGrpcClient orderGrpcClient;

    public Set<Long> customerIds() {
        // Identity adds partners who use the app to ROLE_USER, with or without a subscription.
        Set<Long> customers = new HashSet<>(identityGrpcClient.getUserIdsByRoles(List.of(CUSTOMER_ROLE)));
        Set<Long> partners = new HashSet<>(identityGrpcClient.getUserIdsByRoles(PARTNER_ROLES));
        customers.removeAll(partners);
        partners.retainAll(subscriberIds());
        customers.addAll(partners);
        return customers;
    }

    /**
     * Left out of subscription numbers: the team and deleted accounts, whose subscriptions may still run.
     * So the dashboard counts the same people as the customer list.
     */
    public Set<Long> notCustomerIds() {
        return notCustomerIds(customerIds());
    }

    /** Same, for a caller that already has {@link #customerIds()}: saves its three lookups. */
    public Set<Long> notCustomerIds(Set<Long> customerIds) {
        Set<Long> others = subscriberIds();
        others.removeAll(customerIds);
        others.addAll(teamIds());
        return others;
    }

    /** Left out of money and entries. A deleted account's payments and visits still happened, so those stay. */
    public Set<Long> teamIds() {
        return Set.copyOf(identityGrpcClient.getUserIdsByRoles(TEAM_ROLES));
    }

    /** Everyone who has ever had a subscription. */
    private Set<Long> subscriberIds() {
        return new HashSet<>(orderGrpcClient.getFilteredUserIds(null, null, null, null));
    }
}
