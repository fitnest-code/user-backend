package az.fitnest.user.client;

import az.fitnest.user.dto.response.IdentityUserResponse;
import az.fitnest.user.grpc.UserResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class CachedIdentityGrpcClient {

    private final IdentityGrpcClient identityGrpcClient;

    // A null mobile is the fallback below (a real answer has at least ""): never keep it. "unless" excludes sync.
    @Cacheable(cacheNames = "identity_users", key = "#userId", unless = "#result.mobile() == null")
    public IdentityUserResponse getUserById(Long userId) {
        try {
            UserResponse raw = identityGrpcClient.getUserById(userId);
            return toDto(raw);
        } catch (Exception e) {
            // Return minimal DTO instead of throwing - prevents cascade failures
            log.warn("Failed to fetch user {} from identity-backend: {}", userId, e.getMessage());
            return IdentityUserResponse.builder()
                    .userId(userId)
                    .language("AZ")
                    .build();
        }
    }

    @CacheEvict(cacheNames = "identity_users", key = "#userId")
    public IdentityUserResponse updateUserProfile(Long userId, String firstName, String lastName) {
        UserResponse raw = identityGrpcClient.updateUserProfile(userId, firstName, lastName);
        return toDto(raw);
    }

    @CacheEvict(cacheNames = "identity_users", key = "#userId")
    public void updateLanguage(Long userId, String language) {
        identityGrpcClient.updateLanguage(userId, language);
    }

    @CacheEvict(cacheNames = "identity_users", key = "#userId")
    public void updateSetupRequired(Long userId, boolean required) {
        identityGrpcClient.updateSetupRequired(userId, required);
    }

    private IdentityUserResponse toDto(UserResponse r) {
        return IdentityUserResponse.builder()
                .userId(r.getUserId())
                .firstName(r.getFirstName())
                .lastName(r.getLastName())
                .mobile(r.getMobile())
                .email(r.getEmail())
                .profileImageUrl(r.getProfileImageUrl())
                .language(r.getLanguage())
                .setupRequired(r.getSetupRequired())
                .createdAt(r.getCreatedAt())
                .hasLocalPassword(r.getHasLocalPassword())
                .hasSocialLogin(r.getHasSocialLogin())
                .build();
    }
}
