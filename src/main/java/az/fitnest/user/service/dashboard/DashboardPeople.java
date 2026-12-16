package az.fitnest.user.service.dashboard;

import az.fitnest.user.client.DevicePlatformGrpcClient;
import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/** Names, phones and devices for the dashboard lists. */
@Component
@RequiredArgsConstructor
@Slf4j
class DashboardPeople {

    private final UserProfileRepository userProfileRepository;
    private final IdentityGrpcClient identityGrpcClient;
    private final DevicePlatformGrpcClient devicePlatformGrpcClient;

    /** {@code registeredAt} is Baku local time. */
    record Person(String fullName, String phone, LocalDateTime registeredAt) {
        static final Person UNKNOWN = new Person("", "", null);
    }

    Map<Long, Person> find(Collection<Long> userIds) {
        List<Long> ids = userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return new HashMap<>();
        }
        Map<Long, String> names = new HashMap<>();
        userProfileRepository.findAllByUserIdIn(ids, Pageable.unpaged()).forEach(profile -> names.put(
                profile.getUserId(),
                (Objects.toString(profile.getFirstName(), "") + " " + Objects.toString(profile.getLastName(), "")).trim()));
        Map<Long, Person> people = new HashMap<>();
        identityGrpcClient.getUsersByIds(ids).forEach(user -> people.put(user.getUserId(), new Person(
                names.getOrDefault(user.getUserId(), ""), user.getMobile(), toBaku(user.getCreatedAt()))));
        names.forEach((id, name) -> people.putIfAbsent(id, new Person(name, "", null)));
        return people;
    }

    private static final Map<String, String> PLATFORM_NAMES = Map.of("IOS", "iOS", "ANDROID", "Android");

    /** shortcut: one small call per customer, so only for a page of them; a batch call would lift that. */
    Map<Long, String> platforms(Collection<Long> userIds) {
        Map<Long, String> platforms = new ConcurrentHashMap<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            userIds.forEach(id -> executor.submit(() -> {
                try {
                    String platform = devicePlatformGrpcClient.getUserPlatform(id);
                    String name = PLATFORM_NAMES.get(platform);
                    if (name != null) {
                        platforms.put(id, name);
                    }
                } catch (Exception e) {
                    log.debug("Platform lookup failed for {}: {}", id, e.getMessage());
                }
            }));
        }
        return new HashMap<>(platforms); // unlike the concurrent one, it can be asked for null
    }

    private static LocalDateTime toBaku(String utc) {
        return utc == null || utc.isBlank() ? null : LocalDateTime.parse(utc)
                .atOffset(ZoneOffset.UTC).atZoneSameInstant(ZoneId.of("Asia/Baku")).toLocalDateTime();
    }
}
