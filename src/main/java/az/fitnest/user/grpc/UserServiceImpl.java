package az.fitnest.user.grpc;

import az.fitnest.user.client.CachedIdentityGrpcClient;
import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.model.entity.UserProfile;
import az.fitnest.user.repository.UserProfileRepository;
import io.grpc.stub.StreamObserver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import az.fitnest.user.dto.response.IdentityUserResponse;
import net.devh.boot.grpc.server.service.GrpcService;

@GrpcService
public class UserServiceImpl extends UserServiceGrpc.UserServiceImplBase {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(UserServiceImpl.class);

    @Autowired
    private UserProfileRepository userProfileRepository;
    @Autowired
    private CachedIdentityGrpcClient cachedIdentityGrpcClient;
    @Autowired
    private IdentityGrpcClient identityGrpcClient;

    // Admin pages ask for one page of rows (≤100); headroom for list exports.
    private static final int MAX_BATCH = 500;

    @Value("${app.base-url}")
    private String baseUrl;

    @Override
    public void getUserById(GetUserByIdRequest request, StreamObserver<UserResponse> responseObserver) {
        IdentityUserResponse identity = null;
        try {
            identity = cachedIdentityGrpcClient.getUserById(request.getUserId());
        } catch (Exception e) {
            log.warn("Failed to fetch user {} from identity-backend: {}", request.getUserId(), e.getMessage());
        }
        UserResponse.Builder builder = UserResponse.newBuilder();
        builder.setUserId(request.getUserId());
        if (identity != null) {
            builder.setFirstName(identity.firstName() != null ? identity.firstName() : "");
            builder.setLastName(identity.lastName() != null ? identity.lastName() : "");
            builder.setEmail(identity.email() != null ? identity.email() : "");
            builder.setMobile(identity.mobile() != null ? identity.mobile() : "");
            builder.setProfileImageUrl(identity.profileImageUrl() != null ? identity.profileImageUrl() : "");
            builder.setSetupRequired(identity.setupRequired() != null ? identity.setupRequired() : false);
            builder.setLanguage(identity.language() != null ? identity.language() : "");
            builder.setCreatedAt(identity.createdAt() != null ? identity.createdAt() : "");
        }

        userProfileRepository.findById(request.getUserId()).ifPresent(profile -> applyProfile(builder, profile));

        responseObserver.onNext(builder.build());
        responseObserver.onCompleted();
    }

    /**
     * Batch lookup for admin lists: account data (mobile, status) from identity-backend,
     * name, photo and gender from the profiles this service owns. One identity call and one profile query.
     */
    @Override
    public void getUsersByIds(GetUsersByIdsRequest request, StreamObserver<GetUsersByIdsResponse> responseObserver) {
        java.util.List<Long> ids = request.getUserIdsList().stream().distinct().toList();
        if (ids.size() > MAX_BATCH) {
            responseObserver.onError(io.grpc.Status.INVALID_ARGUMENT
                    .withDescription("At most " + MAX_BATCH + " user ids per call").asException());
            return;
        }
        java.util.Map<Long, UserResponse.Builder> byId = new java.util.LinkedHashMap<>();
        try {
            for (UserResponse u : identityGrpcClient.getUsersByIds(ids)) {
                // Only the display fields list screens need; role, lock and session state stay in identity.
                byId.put(u.getUserId(), UserResponse.newBuilder()
                        .setUserId(u.getUserId())
                        .setMobile(u.getMobile())
                        .setStatus(u.getStatus())
                        .setFirstName(u.getFirstName())
                        .setLastName(u.getLastName()));
            }
        } catch (Exception e) {
            log.warn("Failed to fetch {} users from identity-backend: {}", ids.size(), e.getMessage());
        }
        for (UserProfile profile : userProfileRepository.findAllById(ids)) {
            applyProfile(byId.computeIfAbsent(profile.getUserId(), id -> UserResponse.newBuilder().setUserId(id)), profile);
        }
        GetUsersByIdsResponse.Builder response = GetUsersByIdsResponse.newBuilder();
        byId.values().forEach(b -> response.addUsers(b.build()));
        responseObserver.onNext(response.build());
        responseObserver.onCompleted();
    }

    /** Ids only (no PII). Name text is folded here so callers send raw input. */
    // shortcut: no caller auth on gRPC (platform-wide gap, tracked); ids only, min 2 chars, max 500
    @Override
    public void searchUserIdsByName(SearchUserIdsByNameRequest request, StreamObserver<SearchUserIdsByNameResponse> responseObserver) {
        String q = az.fitnest.user.util.NameFold.normalize(request.getQuery());
        SearchUserIdsByNameResponse.Builder response = SearchUserIdsByNameResponse.newBuilder();
        if (q != null && az.fitnest.user.util.NameFold.fold(q).length() >= 2) {
            int limit = request.getLimit() <= 0 ? MAX_BATCH : Math.min(request.getLimit(), MAX_BATCH);
            response.addAllUserIds(userProfileRepository.searchIdsByFoldedName(
                    az.fitnest.user.util.NameFold.escapeLike(az.fitnest.user.util.NameFold.fold(q)), limit));
        }
        responseObserver.onNext(response.build());
        responseObserver.onCompleted();
    }

    private void applyProfile(UserResponse.Builder builder, UserProfile profile) {
        if (profile.getGender() != null) {
            builder.setGender(profile.getGender().name());
        }
        if (profile.getFirstName() != null && !profile.getFirstName().isBlank()) {
            builder.setFirstName(profile.getFirstName());
        }
        if (profile.getLastName() != null && !profile.getLastName().isBlank()) {
            builder.setLastName(profile.getLastName());
        }
        if (profile.getProfileImageUrl() != null && !profile.getProfileImageUrl().isBlank()) {
            String imgUrl = profile.getProfileImageUrl();
            if (imgUrl.startsWith("http")) {
                builder.setProfileImageUrl(imgUrl);
            } else {
                if (!imgUrl.startsWith("/")) {
                    imgUrl = "/api/v1/me/profile/images/" + imgUrl;
                }
                builder.setProfileImageUrl(baseUrl + imgUrl);
            }
        }
    }
}