package az.fitnest.user.configuration;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.concurrent.TimeUnit;

/**
 * @author: nijataghayev
 */

@Configuration
@EnableCaching
@EnableScheduling
// The only cache manager (RedisConfig used to override it with a 1-hour TTL for every cache).
// shortcut: in-process caches, cleared by Kafka group "user-backend", which reaches one pod per event;
// fine at 1 replica, switch to a shared cache or per-pod group ids before scaling out.
public class CacheConfig {

    @Bean
    public CacheManager cacheManager() {
        org.springframework.cache.support.SimpleCacheManager manager = new org.springframework.cache.support.SimpleCacheManager();
        manager.setCaches(java.util.Arrays.asList(
                new org.springframework.cache.caffeine.CaffeineCache("dashboard-kpi",
                        Caffeine.newBuilder().expireAfterWrite(1, TimeUnit.HOURS).maximumSize(100).build()),
                new org.springframework.cache.caffeine.CaffeineCache("dashboard-growth",
                        Caffeine.newBuilder().expireAfterWrite(1, TimeUnit.HOURS).maximumSize(100).build()),
                // Evicted on subscription-events / subscription-freeze-events (see listeners).
                // Short TTL is a safety net if a Kafka message is missed (was 10m — left Bitmiş
                // showing Aktiv rows after order-backend deploy until cache expired).
                new org.springframework.cache.caffeine.CaffeineCache("admin-users",
                        Caffeine.newBuilder().expireAfterWrite(2, TimeUnit.MINUTES).maximumSize(200).build()),
                // Admin customers table; evicted together with admin-users.
                new org.springframework.cache.caffeine.CaffeineCache("admin-customers",
                        Caffeine.newBuilder().expireAfterWrite(2, TimeUnit.MINUTES).maximumSize(200).build()),
                // Who counts as a customer (and who has subscribed): one load shared by list, cards and dashboards.
                new org.springframework.cache.caffeine.CaffeineCache("customer-ids",
                        Caffeine.newBuilder().expireAfterWrite(60, TimeUnit.SECONDS).maximumSize(1).build()),
                // Customers page cards + 30-day trends; evicted with the lists, never stored when a trend source failed.
                new org.springframework.cache.caffeine.CaffeineCache("admin-customers-summary",
                        Caffeine.newBuilder().expireAfterWrite(2, TimeUnit.MINUTES).maximumSize(1).build()),
                new org.springframework.cache.caffeine.CaffeineCache("user-statistics",
                        Caffeine.newBuilder().expireAfterWrite(2, TimeUnit.MINUTES).maximumSize(10).build()),
                new org.springframework.cache.caffeine.CaffeineCache("identity_users",
                        Caffeine.newBuilder().expireAfterWrite(15, TimeUnit.MINUTES).maximumSize(5000).build()),
                new org.springframework.cache.caffeine.CaffeineCache("user_summaries",
                        Caffeine.newBuilder().expireAfterWrite(5, TimeUnit.MINUTES).maximumSize(5000).build()),
                new org.springframework.cache.caffeine.CaffeineCache("user_me",
                        Caffeine.newBuilder().expireAfterWrite(5, TimeUnit.MINUTES).maximumSize(5000).build()),
                new org.springframework.cache.caffeine.CaffeineCache("languages",
                        Caffeine.newBuilder().expireAfterWrite(1, TimeUnit.HOURS).maximumSize(100).build()),
                // Dashboard V2 parallel APIs — short TTL; block failures are soft (blockErrors).
                new org.springframework.cache.caffeine.CaffeineCache("dashboard-v2-summary",
                        Caffeine.newBuilder().expireAfterWrite(5, TimeUnit.MINUTES).maximumSize(200).build()),
                new org.springframework.cache.caffeine.CaffeineCache("dashboard-v2-customers",
                        Caffeine.newBuilder().expireAfterWrite(5, TimeUnit.MINUTES).maximumSize(200).build()),
                // Goals (app profile setup, website BMI); evicted by GoalReferenceServiceImpl writes.
                goalCache("goals-all"), goalCache("goal-by-code"),
                goalCache("public-goals-all"), goalCache("public-goal-by-code")
        ));
        return manager;
    }

    private static org.springframework.cache.caffeine.CaffeineCache goalCache(String name) {
        return new org.springframework.cache.caffeine.CaffeineCache(name,
                Caffeine.newBuilder().expireAfterWrite(1, TimeUnit.HOURS).maximumSize(500).build());
    }
}
