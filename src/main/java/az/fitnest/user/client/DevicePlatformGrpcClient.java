package az.fitnest.user.client;

import az.fitnest.notifications.grpc.DevicePlatformServiceGrpc;
import az.fitnest.notifications.grpc.GetUserPlatformRequest;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Which phone a user has. Logins know it for almost everyone; the push registration only exists for
 * people who allowed notifications and are logged in, so it just fills the gaps.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DevicePlatformGrpcClient {

    private static final String UNKNOWN = "UNKNOWN";
    private static final Set<String> PHONES = Set.of("IOS", "ANDROID");

    private final IdentityAnalyticsGrpcClient identityAnalyticsGrpcClient;

    @GrpcClient("notifications-backend")
    private DevicePlatformServiceGrpc.DevicePlatformServiceBlockingStub devicePlatformStub;

    /** "IOS", "ANDROID" or "UNKNOWN". */
    public String getUserPlatform(Long userId) {
        return getPlatforms(List.of(userId)).getOrDefault(userId, UNKNOWN);
    }

    /** "IOS" or "ANDROID" by user id; unknown ones are left out. Never throws. */
    public Map<Long, String> getPlatforms(Collection<Long> userIds) {
        List<Long> ids = userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return new HashMap<>();
        }
        Map<Long, String> platforms = new ConcurrentHashMap<>();
        try {
            platforms.putAll(identityAnalyticsGrpcClient.getPlatforms(ids));
        } catch (Exception e) {
            log.warn("Login platform lookup failed for {} users: {}", ids.size(), e.getMessage());
        }
        List<Long> missing = ids.stream().filter(id -> !platforms.containsKey(id)).toList();
        // shortcut: one small call per user the logins do not know (few); a batch call would lift that.
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            missing.forEach(id -> executor.submit(() -> {
                try {
                    String platform = pushPlatform(id);
                    if (PHONES.contains(platform)) {
                        platforms.put(id, platform);
                    }
                } catch (Exception e) {
                    log.debug("Push platform lookup failed for {}: {}", id, e.getMessage());
                }
            }));
        }
        return new HashMap<>(platforms); // unlike the concurrent one, it can be asked for null
    }

    String pushPlatform(Long userId) {
        return devicePlatformStub.withDeadlineAfter(5, TimeUnit.SECONDS)
                .getUserPlatform(GetUserPlatformRequest.newBuilder().setUserId(userId).build())
                .getPlatform();
    }
}
