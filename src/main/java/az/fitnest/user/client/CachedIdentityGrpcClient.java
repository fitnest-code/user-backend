package az.fitnest.user.client;

import az.fitnest.user.dto.response.IdentityUserResponse;
import az.fitnest.user.grpc.UserResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CachedIdentityGrpcClient {

    private final IdentityGrpcClient identityGrpcClient;

    @Cacheable(cacheNames = "identity_users", key = "#userId", sync = true)
    public IdentityUserResponse getUserById(Long userId) {
        UserResponse raw = identityGrpcClient.getUserById(userId);
        return toDto(raw);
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
                .build();
    }
}
