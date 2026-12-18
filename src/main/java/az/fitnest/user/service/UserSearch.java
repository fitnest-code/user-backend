package az.fitnest.user.service;

import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.repository.UserProfileRepository;
import az.fitnest.user.service.impl.AdminUserServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The one place that decides which user ids match a free-text search (profile fields, numeric id, mobile). */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserSearch {

    private final UserProfileRepository userProfileRepository;
    private final IdentityGrpcClient identityGrpcClient;

    public static Long parseUserId(String search) {
        try {
            return Long.parseLong(search.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Mobile numbers live in identity. A failure propagates so an empty result is never cached as "no match". */
    public List<Long> mobileMatches(String search) {
        String trimmed = search.trim();
        if (!trimmed.matches(".*\\d.*")) {
            return List.of();
        }
        try {
            return identityGrpcClient.searchUserIdsByMobile(trimmed);
        } catch (RuntimeException e) {
            log.warn("Failed to search users by mobile via gRPC: {}", e.getMessage());
            throw e;
        }
    }

    /** Numeric id + profile LIKE + mobile. With tolerateMobileFailure the mobile part is skipped when identity is down. */
    public Set<Long> matchIds(String search, boolean tolerateMobileFailure) {
        String trimmed = search.trim();
        Long numeric = parseUserId(trimmed);
        Set<Long> matches = new LinkedHashSet<>();
        if (numeric != null) {
            matches.add(numeric);
        }
        matches.addAll(userProfileRepository.searchIdsByQuery(AdminUserServiceImpl.escapeLike(trimmed), numeric));
        try {
            matches.addAll(mobileMatches(trimmed));
        } catch (RuntimeException e) {
            if (!tolerateMobileFailure) {
                throw e;
            }
        }
        return matches;
    }
}
