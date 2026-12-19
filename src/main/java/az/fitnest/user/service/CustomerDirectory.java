package az.fitnest.user.service;

import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.client.OrderGrpcClient;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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

    private static final String CACHE = "customer-ids";
    private static final ExecutorService CALLS = Executors.newVirtualThreadPerTaskExecutor();

    private final IdentityGrpcClient identityGrpcClient;
    private final OrderGrpcClient orderGrpcClient;
    private final CacheManager cacheManager;

    /** One cold load serves the list, the cards and the dashboards for the cache's short TTL. */
    private record Ids(Set<Long> customers, Set<Long> subscribers) {}

    /** Read-only: shared by every caller until it expires. */
    public Set<Long> customerIds() {
        return ids().customers();
    }

    /** Customers who signed in but have not finished registration ("Qeydiyyat tamamlanmayıb"). */
    public Set<Long> pendingRegistrationIds() {
        Set<Long> customers = customerIds();
        Set<Long> pending = new HashSet<>(identityGrpcClient.getUserIdsByRoles(List.of(CUSTOMER_ROLE), List.of("PENDING_REGISTRATION")));
        pending.retainAll(customers);
        return pending;
    }

    /**
     * Left out of subscription numbers: the team and deleted accounts, whose subscriptions may still run.
     * So the dashboard counts the same people as the customer list.
     */
    public Set<Long> notCustomerIds() {
        return notCustomerIds(customerIds());
    }

    /** Same, for a caller that already has {@link #customerIds()}. */
    public Set<Long> notCustomerIds(Set<Long> customerIds) {
        Set<Long> others = new HashSet<>(ids().subscribers());
        others.removeAll(customerIds);
        others.addAll(teamIds());
        return others;
    }

    /** Left out of money and entries. A deleted account's payments and visits still happened, so those stay. */
    public Set<Long> teamIds() {
        return Set.copyOf(identityGrpcClient.getUserIdsByRoles(TEAM_ROLES));
    }

    private Ids ids() {
        // Cache.get(key, loader) loads once per key: concurrent misses wait for the same load.
        return cacheManager.getCache(CACHE).get("all", this::load);
    }

    private Ids load() {
        // Identity adds partners who use the app to ROLE_USER, with or without a subscription.
        // The two identity calls run alongside order, which stays on the request thread so it carries the request id.
        CompletableFuture<List<Long>> users = CompletableFuture.supplyAsync(() -> identityGrpcClient.getUserIdsByRoles(List.of(CUSTOMER_ROLE)), CALLS);
        CompletableFuture<List<Long>> partnerIds = CompletableFuture.supplyAsync(() -> identityGrpcClient.getUserIdsByRoles(PARTNER_ROLES), CALLS);
        // Everyone who has ever had a subscription.
        Set<Long> subscribers = new HashSet<>(orderGrpcClient.getFilteredUserIds(null, null, null, null));
        Set<Long> customers = new HashSet<>(join(users));
        Set<Long> partners = new HashSet<>(join(partnerIds));
        customers.removeAll(partners);
        partners.retainAll(subscribers);
        customers.addAll(partners);
        return new Ids(Set.copyOf(customers), Set.copyOf(subscribers));
    }

    /** Rethrows the call's own error (e.g. gRPC UNAVAILABLE), so the API maps it to 503 rather than a generic 500. */
    private static <T> T join(CompletableFuture<T> call) {
        try {
            return call.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) throw cause;
            throw e;
        }
    }
}
