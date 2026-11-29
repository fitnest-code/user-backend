package az.fitnest.user.service.impl;

import az.fitnest.user.service.AdminUserService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

/**
 * Any {@code subscription-events} message can change Bitmiş/Aktiv aggregates or list rows
 * (assign, renew, expire, upgrade, limit edits, check-in that finishes a plan, home-gym, …).
 * Always clear admin list + statistics + dashboard-v2 caches — selective allowlists previously
 * left stats stale when order-backend published CHECKIN/LIMIT_UPDATED after a status flip, or
 * never published EXPIRED/UPGRADED at all.
 * Freeze transitions arrive on {@code subscription-freeze-events} — see
 * {@link FreezeSubscriptionEventListener}.
 */
@Service
@RequiredArgsConstructor
public class SubscriptionEventListener {

    private final CacheManager cacheManager;
    private final AdminUserService adminUserService;

    @KafkaListener(topics = "subscription-events", groupId = "user-backend")
    public void handleSubscriptionEvent(Map<String, Object> event) {
        if (event == null) {
            return;
        }
        Long userId = parseUserId(event.get("userId"));
        if (userId != null) {
            Cache userMeCache = cacheManager.getCache("user_me");
            if (userMeCache != null) {
                userMeCache.evict(userId);
            }
        }
        adminUserService.invalidateListCaches();
    }

    private static Long parseUserId(Object userIdObj) {
        if (userIdObj instanceof Number number) {
            return number.longValue();
        }
        if (userIdObj instanceof String text) {
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
