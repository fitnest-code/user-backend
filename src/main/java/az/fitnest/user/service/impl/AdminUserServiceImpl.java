package az.fitnest.user.service.impl;

import az.fitnest.user.client.IdentityGrpcClient;
import az.fitnest.user.client.OrderGrpcClient;
import az.fitnest.user.client.PaymentCoinGrpcClient;
import az.fitnest.user.dto.PaginatedResponse;
import az.fitnest.user.dto.response.AdminUserResponse;
import az.fitnest.user.dto.response.UserStatisticsResponse;
import az.fitnest.user.model.entity.UserProfile;
import az.fitnest.user.repository.UserProfileRepository;
import az.fitnest.user.service.AdminUserService;
import az.fitnest.user.service.CustomerDirectory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserServiceImpl implements AdminUserService {

    private final UserProfileRepository userProfileRepository;
    private final IdentityGrpcClient identityGrpcClient;
    private final OrderGrpcClient orderGrpcClient;
    private final az.fitnest.user.repository.GoalReferenceRepository goalReferenceRepository;
    private final az.fitnest.user.client.DevicePlatformGrpcClient devicePlatformGrpcClient;
    private final CatalogGrpcClient catalogGrpcClient;
    private final PaymentCoinGrpcClient paymentCoinGrpcClient;
    private final CustomerDirectory customerDirectory;
    private final az.fitnest.user.service.UserSearch userSearch;
    private final az.fitnest.user.grpc.IdentityAnalyticsGrpcClient identityAnalyticsClient;

    private static final java.util.concurrent.ExecutorService grpcExecutor = 
        java.util.concurrent.Executors.newFixedThreadPool(16, new java.util.concurrent.ThreadFactory() {
            private final java.util.concurrent.atomic.AtomicInteger counter = new java.util.concurrent.atomic.AtomicInteger(1);
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "grpc-client-pool-" + counter.getAndIncrement());
                t.setDaemon(true);
                return t;
            }
        });

    @Override
    @Transactional(readOnly = true)
    public az.fitnest.user.dto.response.AdminUserDetailResponse getUserDetail(Long userId) {
        log.info("Fetching detailed user info for admin. User ID: {}", userId);

        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User profile not found: " + userId));

        String fullName = (profile.getFirstName() != null ? profile.getFirstName() : "") +
                         (profile.getLastName() != null ? " " + profile.getLastName() : "");

        String registerDate = "";
        String phoneNumber = "";
        String email = profile.getEmail();
        String role = "";
        try {
            var identityUser = identityGrpcClient.getUserById(userId);
            registerDate = identityUser.getCreatedAt();
            phoneNumber = identityUser.getMobile();
            role = identityUser.getRole();
            if (email == null || email.isEmpty()) {
                email = identityUser.getEmail();
            }
        } catch (Exception e) {
            log.warn("Failed to fetch identity info for user detail {}: {}", userId, e.getMessage());
        }

        String platform = "N/A";
        try {
            platform = devicePlatformGrpcClient.getUserPlatform(userId);
        } catch (Exception e) {
            log.warn("Failed to fetch platform info for user detail {}: {}", userId, e.getMessage());
        }

        String goalTitle = "N/A";
        if (profile.getGoalCode() != null) {
            goalTitle = goalReferenceRepository.findById(profile.getGoalCode())
                    .map(az.fitnest.user.model.entity.GoalReference::getTitle)
                    .orElse("N/A");
        }

        Double bmi = null;
        if (profile.getHeightCm() != null && profile.getWeightKg() != null && profile.getHeightCm() > 0) {
            double heightMeters = profile.getHeightCm() / 100.0;
            bmi = profile.getWeightKg() / (heightMeters * heightMeters);
            bmi = Math.round(bmi * 10.0) / 10.0;
        }

        java.math.BigDecimal coinBalance = java.math.BigDecimal.ZERO;
        java.math.BigDecimal coinAznEquivalent = java.math.BigDecimal.ZERO;
        try {
            PaymentCoinGrpcClient.CoinWalletSnapshot coins = paymentCoinGrpcClient.getCoinWallet(userId);
            if (coins.coinBalance() != null) {
                coinBalance = coins.coinBalance();
            }
            if (coins.aznEquivalent() != null) {
                coinAznEquivalent = coins.aznEquivalent();
            }
        } catch (Exception e) {
            log.warn("Failed to fetch coin wallet for user detail {}: {}", userId, e.getMessage());
        }

        String paymentMethod = null;
        try {
            var activeSubscription = orderGrpcClient.getActiveSubscription(userId);
            var detectedMethods = paymentCoinGrpcClient.getLatestPaymentMethods(java.util.List.of(userId));
            paymentMethod = resolvePaymentMethod(activeSubscription, detectedMethods.get(userId));
        } catch (Exception e) {
            log.warn("Failed to resolve payment method for user detail {}: {}", userId, e.getMessage());
        }

        return az.fitnest.user.dto.response.AdminUserDetailResponse.builder()
                .userId(userId)
                .fullName(fullName.trim())
                .registrationDate(registerDate)
                .platform(platform)
                .phoneNumber(phoneNumber)
                .email(email)
                .birthDate(profile.getBirthDate())
                .goalTitle(goalTitle)
                .height(profile.getHeightCm())
                .weight(profile.getWeightKg())
                .bmiIndex(bmi)
                .role(role)
                .coinBalance(coinBalance)
                .coinAznEquivalent(coinAznEquivalent)
                .paymentMethod(paymentMethod)
                .build();
    }

    // Caching strategy note: Use a short TTL (2-5 minutes) for admin-users cache in your cache configuration (e.g., Redis, Ehcache).
    // Cached in Caffeine (user-statistics); invalidated on freeze/lifecycle Kafka events.
    @Override
    @Cacheable(value = "admin-users", key = "{#pageable.pageNumber, #pageable.pageSize, #packageId, #packageDuration, #subscriptionStatus, #sort, #search, #roles, #registrationFrom, #registrationTo}")
    public PaginatedResponse<AdminUserResponse> getAllUsers(Pageable pageable, Long packageId, Integer packageDuration, String subscriptionStatus, String sort, String search, List<String> roles,
            java.time.LocalDate registrationFrom, java.time.LocalDate registrationTo) {
        return pageUsers(pageable, packageId, packageDuration, subscriptionStatus, sort, search, roles, registrationFrom, registrationTo,
                profiles -> mapToResponse(profiles, roles));
    }

    @Override
    public <T> PaginatedResponse<T> pageUsers(Pageable pageable, Long packageId, Integer packageDuration, String subscriptionStatus, String sort, String search, List<String> roles,
            java.time.LocalDate registrationFrom, java.time.LocalDate registrationTo,
            java.util.function.Function<List<UserProfile>, List<T>> toRows) {
        log.info("Fetching all users with filters: packageId={}, duration={}, status={}, sort={}, hasSearch={}, roles={}", packageId, packageDuration, subscriptionStatus, sort, search != null && !search.isBlank(), roles);

        List<Long> filteredUserIds = null;
        String orderSort = null;
        org.springframework.data.domain.Sort localSort = org.springframework.data.domain.Sort.unsorted();

        if (sort != null) {
            if (sort.equalsIgnoreCase("finishDate_asc")) orderSort = "FINISH_DATE_ASC";
            else if (sort.equalsIgnoreCase("finishDate_desc")) orderSort = "FINISH_DATE_DESC";
            else if (sort.equalsIgnoreCase("newest")) localSort = org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "userId");
            else if (sort.equalsIgnoreCase("name_asc")) localSort = org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.ASC, "firstName");
            else if (sort.equalsIgnoreCase("name_desc")) localSort = org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "firstName");
            else if (sort.equalsIgnoreCase("registrationDate_desc")) localSort = org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "userId");
            else if (sort.equalsIgnoreCase("registrationDate_asc")) localSort = org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.ASC, "userId");
        }

        if (localSort.isSorted()) {
            pageable = org.springframework.data.domain.PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), localSort);
        }

        // A failed filter lookup must fail the request: carrying on would quietly show every user
        // under a filter the admin believes is applied.
        // Not a subscription status: an account status kept by identity, so order is not asked for it.
        if (PENDING_REGISTRATION.equalsIgnoreCase(subscriptionStatus)) {
            filteredUserIds = new ArrayList<>(customerDirectory.pendingRegistrationIds());
            subscriptionStatus = null;
        }
        if (packageId != null || packageDuration != null || subscriptionStatus != null || orderSort != null) {
            List<Long> orderIds = orderGrpcClient.getFilteredUserIds(packageId, packageDuration, subscriptionStatus, orderSort);
            log.info("Filtered user IDs from order-backend: {}", orderIds.size());
            filteredUserIds = filteredUserIds == null ? orderIds : intersectKeepingOrder(orderIds, filteredUserIds);
        }

        if (roles != null && !roles.isEmpty()) {
            List<Long> roleUserIds = userIdsByRoles(roles);
            filteredUserIds = intersect(filteredUserIds, roleUserIds);
            log.info("Filtered user IDs by roles {}: {}", roles, roleUserIds.size());
        }

        if (registrationFrom != null && registrationTo != null) {
            List<Long> registered = identityAnalyticsClient.getRegistrations(registrationFrom, registrationTo).stream()
                    .map(az.fitnest.identity.grpc.Registration::getUserId).toList();
            filteredUserIds = intersect(filteredUserIds, registered);
        }

        boolean hasSearch = search != null && !search.trim().isEmpty();

        Page<UserProfile> profiles;
        if (filteredUserIds != null) {
            if (filteredUserIds.isEmpty()) {
                return new PaginatedResponse<>(List.of(), 0, pageable.getPageNumber() + 1, pageable.getPageSize());
            }

            if (hasSearch) {
                java.util.Set<Long> searchMatchIds = userSearch.matchIds(search, false);
                filteredUserIds = filteredUserIds.stream()
                        .filter(searchMatchIds::contains)
                        .collect(Collectors.toList());

                if (filteredUserIds.isEmpty()) {
                    return new PaginatedResponse<>(List.of(), 0, pageable.getPageNumber() + 1, pageable.getPageSize());
                }
            }

            boolean isIdBasedSort = sort == null 
                    || sort.equalsIgnoreCase("newest") 
                    || sort.equalsIgnoreCase("registrationDate_desc") 
                    || sort.equalsIgnoreCase("registrationDate_asc");

            if (orderSort != null || isIdBasedSort) {
                List<Long> mutableIds = new java.util.ArrayList<>(filteredUserIds);
                if (isIdBasedSort) {
                    if (sort == null || sort.equalsIgnoreCase("newest") || sort.equalsIgnoreCase("registrationDate_desc")) {
                        mutableIds.sort(java.util.Comparator.reverseOrder());
                    } else {
                        mutableIds.sort(java.util.Comparator.naturalOrder());
                    }
                }

                int start = (int) Math.min(pageable.getOffset(), Integer.MAX_VALUE); // huge page: clamp so it yields an empty page, not a negative index
                int end = Math.min(start + pageable.getPageSize(), mutableIds.size());
                if (start >= mutableIds.size()) {
                    return new PaginatedResponse<>(List.of(), mutableIds.size(), pageable.getPageNumber() + 1, pageable.getPageSize());
                }

                // Only fetch user profiles for the current page of user IDs
                List<Long> pageIds = mutableIds.subList(start, end);
                List<T> items = toRows.apply(profilesInOrder(pageIds));
                return new PaginatedResponse<>(items, mutableIds.size(), pageable.getPageNumber() + 1, pageable.getPageSize());
            } else {
                // Name-based sort: sort in-memory using lightweight name projections
                List<UserProfileRepository.UserIdNameProjection> nameList = fetchNamesInBatches(filteredUserIds);
                final boolean asc = sort != null && sort.equalsIgnoreCase("name_asc");
                java.text.Collator collator = AZ_COLLATOR;
                // A customer without a profile has no name: keep them (as id sorts do) so the total matches, last either way.
                java.util.Set<Long> named = nameList.stream().map(UserProfileRepository.UserIdNameProjection::getUserId).collect(Collectors.toSet());
                for (Long id : filteredUserIds) {
                    if (!named.contains(id)) nameList.add(new NoName(id));
                }
                java.util.Comparator<UserProfileRepository.UserIdNameProjection> byName = java.util.Comparator.comparing(
                        AdminUserServiceImpl::fullName, collator);
                nameList.sort(java.util.Comparator
                        .comparing((UserProfileRepository.UserIdNameProjection p) -> fullName(p).isEmpty())
                        .thenComparing(asc ? byName : byName.reversed()));

                int start = (int) Math.min(pageable.getOffset(), Integer.MAX_VALUE); // huge page: clamp so it yields an empty page, not a negative index
                int end = Math.min(start + pageable.getPageSize(), nameList.size());
                if (start >= nameList.size()) {
                    return new PaginatedResponse<>(List.of(), nameList.size(), pageable.getPageNumber() + 1, pageable.getPageSize());
                }
                List<Long> pageIds = nameList.subList(start, end).stream()
                        .map(UserProfileRepository.UserIdNameProjection::getUserId)
                        .collect(Collectors.toList());

                List<T> items = toRows.apply(profilesInOrder(pageIds));
                return new PaginatedResponse<>(items, nameList.size(), pageable.getPageNumber() + 1, pageable.getPageSize());
            }
        } else if (hasSearch) {
            Long searchUserId = az.fitnest.user.service.UserSearch.parseUserId(search);
            List<Long> mobileUserIds = userSearch.mobileMatches(search);

            if (mobileUserIds != null && !mobileUserIds.isEmpty()) {
                profiles = userProfileRepository.searchByQueryOrUserIds(escapeLike(search.trim()), searchUserId, mobileUserIds, pageable);
            } else {
                profiles = userProfileRepository.searchByQuery(escapeLike(search.trim()), searchUserId, pageable);
            }
        } else {
            profiles = userProfileRepository.findAll(pageable);
        }

        List<T> items = toRows.apply(profiles.getContent());

        return new PaginatedResponse<>(
                items,
                profiles.getTotalElements(),
                profiles.getNumber() + 1,
                profiles.getSize()
        );
    }

    /**
     * Azerbaijani alphabet order, case ignored. The JDK's own "az" collation puts Ə, ı and Ö/Ş in the
     * wrong places, so the alphabet is spelled out. Letters outside it (e.g. Cyrillic) sort after.
     */
    private static final java.text.Collator AZ_COLLATOR = azCollator();

    private static java.text.Collator azCollator() {
        try {
            java.text.RuleBasedCollator c = new java.text.RuleBasedCollator(
                    "< a,A < b,B < c,C < ç,Ç < d,D < e,E < ə,Ə < f,F < g,G < ğ,Ğ < h,H < x,X < ı,I < i,İ < j,J"
                            + " < k,K < q,Q < l,L < m,M < n,N < o,O < ö,Ö < p,P < r,R < s,S < ş,Ş < t,T < u,U"
                            + " < ü,Ü < v,V < y,Y < z,Z");
            c.setStrength(java.text.Collator.SECONDARY);
            return c;
        } catch (java.text.ParseException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Profiles for {@code pageIds}, in that order. A user who has not finished signup has no profile
     * yet; an unsaved stub keeps their row (filled from identity) so the page and total stay in step.
     */
    private List<UserProfile> profilesInOrder(List<Long> pageIds) {
        java.util.Map<Long, UserProfile> byId = userProfileRepository.findAllByUserIdIn(pageIds, Pageable.unpaged())
                .stream().collect(Collectors.toMap(UserProfile::getUserId, p -> p, (a, b) -> a));
        return pageIds.stream()
                .map(id -> byId.getOrDefault(id, UserProfile.builder().userId(id).build()))
                .toList();
    }

    private List<Long> userIdsByRoles(List<String> roles) {
        if (!roles.contains(CustomerDirectory.CUSTOMER_ROLE)) {
            return identityGrpcClient.getUserIdsByRoles(roles);
        }
        java.util.Set<Long> cached = customerDirectory.customerIds();
        List<String> others = roles.stream().filter(role -> !role.equals(CustomerDirectory.CUSTOMER_ROLE)).toList();
        if (others.isEmpty()) {
            return List.copyOf(cached);
        }
        java.util.Set<Long> ids = new java.util.HashSet<>(cached);
        ids.addAll(identityGrpcClient.getUserIdsByRoles(others));
        return List.copyOf(ids);
    }

    private List<AdminUserResponse> mapToResponse(List<UserProfile> profiles, List<String> roles) {
        if (profiles.isEmpty()) return List.of();

        List<Long> userIds = profiles.stream().map(UserProfile::getUserId).collect(Collectors.toList());

        boolean fetchSubscriptions = (roles == null || roles.isEmpty() || roles.contains("ROLE_USER"));
        boolean fetchGymAdmins = (roles == null || roles.isEmpty() || roles.contains("ROLE_GYM_ADMIN") || roles.contains("ROLE_GYM_SUPER_ADMIN"));

        // Fetch identity, order and catalog data in parallel using dedicated grpcExecutor pool
        java.util.concurrent.CompletableFuture<java.util.Map<Long, az.fitnest.user.grpc.UserResponse>> identityFuture = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                return identityGrpcClient.getUsersByIds(userIds).stream()
                        .collect(Collectors.toMap(u -> u.getUserId(), u -> u));
            } catch (Exception e) {
                log.warn("Identity gRPC failed", e);
                return java.util.Collections.<Long, az.fitnest.user.grpc.UserResponse>emptyMap();
            }
        }, grpcExecutor);

        java.util.concurrent.CompletableFuture<java.util.Map<Long, az.fitnest.order.grpc.ActiveSubscriptionResponse>> orderFuture;
        if (fetchSubscriptions) {
            orderFuture = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return orderGrpcClient.getActiveSubscriptions(userIds);
                } catch (Exception e) {
                    log.warn("Order gRPC failed", e);
                    return java.util.Collections.<Long, az.fitnest.order.grpc.ActiveSubscriptionResponse>emptyMap();
                }
            }, grpcExecutor);
        } else {
            orderFuture = java.util.concurrent.CompletableFuture.completedFuture(java.util.Collections.emptyMap());
        }

        java.util.concurrent.CompletableFuture<java.util.Map<Long, String>> paymentMethodFuture;
        if (fetchSubscriptions) {
            paymentMethodFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                    () -> paymentCoinGrpcClient.getLatestPaymentMethods(userIds), grpcExecutor);
        } else {
            paymentMethodFuture = java.util.concurrent.CompletableFuture.completedFuture(java.util.Collections.emptyMap());
        }

        java.util.concurrent.CompletableFuture<java.util.List<az.fitnest.catalog.grpc.GymAdminDetail>> catalogFuture;
        if (fetchGymAdmins) {
            catalogFuture = identityFuture.thenApplyAsync(identityMap -> {
                List<String> phoneNumbers = identityMap.values().stream()
                        .map(az.fitnest.user.grpc.UserResponse::getMobile)
                        .filter(p -> p != null && !p.isBlank())
                        .collect(Collectors.toList());
                List<String> emails = new ArrayList<>(profiles.stream()
                        .map(UserProfile::getEmail)
                        .filter(e -> e != null && !e.isBlank())
                        .collect(Collectors.toList()));
                identityMap.values().stream()
                        .map(az.fitnest.user.grpc.UserResponse::getEmail)
                        .filter(e -> e != null && !e.isBlank())
                        .forEach(emails::add);
                List<String> finalEmails = emails.stream().distinct().collect(Collectors.toList());

                try {
                    return catalogGrpcClient.getGymAdminsByUsers(userIds, phoneNumbers, finalEmails).getAdminsList();
                } catch (Exception e) {
                    log.warn("Catalog gRPC failed", e);
                    return java.util.Collections.emptyList();
                }
            }, grpcExecutor);
        } else {
            catalogFuture = java.util.concurrent.CompletableFuture.completedFuture(java.util.Collections.emptyList());
        }

        // Wait for all to finish
        java.util.concurrent.CompletableFuture.allOf(identityFuture, orderFuture, paymentMethodFuture, catalogFuture).join();
        java.util.Map<Long, az.fitnest.user.grpc.UserResponse> identityUsersMap = identityFuture.join();
        java.util.Map<Long, az.fitnest.order.grpc.ActiveSubscriptionResponse> subscriptionMap = orderFuture.join();
        java.util.Map<Long, String> detectedPaymentMethods = paymentMethodFuture.join();
        java.util.List<az.fitnest.catalog.grpc.GymAdminDetail> gymAdminsList = catalogFuture.join();

        return profiles.stream()
                .map(profile -> {
                    String userStatus = "UNKNOWN";
                    String phoneNumber = "";
                    String createdAt = "";
                    String role = "";

                    var identityUser = identityUsersMap.get(profile.getUserId());
                    if (identityUser != null) {
                        userStatus = identityUser.getStatus();
                        phoneNumber = identityUser.getMobile();
                        createdAt = identityUser.getCreatedAt();
                        role = identityUser.getRole();
                    }

                    String subscriptionStatus = "";
                    var sub = subscriptionMap.get(profile.getUserId());
                    if (sub != null) {
                        subscriptionStatus = sub.getSubscriptionStatus();
                    }

                    String fullName = (profile.getFirstName() != null ? profile.getFirstName() : "") +
                                     (profile.getLastName() != null ? " " + profile.getLastName() : "");

                    String gymName = null;
                    Long gymId = null;
                    final Long currentUserId = profile.getUserId();
                    final String currentPhone = identityUser != null ? identityUser.getMobile() : "";
                    final String currentEmail = profile.getEmail() != null ? profile.getEmail() : (identityUser != null ? identityUser.getEmail() : "");

                    // Rows tied to this user beat rows that only share a phone or email; across a user's gyms "Super admin" wins.
                    az.fitnest.catalog.grpc.GymAdminDetail gymAdmin = gymAdminsList.stream()
                            .filter(admin -> {
                                if (admin.getUserId() > 0 && admin.getUserId() == currentUserId) {
                                    return true;
                                }
                                if (currentPhone != null && !currentPhone.isBlank() && currentPhone.equalsIgnoreCase(admin.getPhoneNumber())) {
                                    return true;
                                }
                                if (currentEmail != null && !currentEmail.isBlank() && currentEmail.equalsIgnoreCase(admin.getEmail())) {
                                    return true;
                                }
                                return false;
                            })
                            .min(java.util.Comparator
                                    .comparing((az.fitnest.catalog.grpc.GymAdminDetail admin) -> admin.getUserId() != currentUserId)
                                    .thenComparing(admin -> !"Super admin".equalsIgnoreCase(admin.getRole().trim())))
                            .orElse(null);

                    if (gymAdmin != null) {
                        gymName = gymAdmin.getGymName();
                        gymId = gymAdmin.getGymId() > 0 ? gymAdmin.getGymId() : null;
                        String gymRole = gymAdmin.getRole();
                        if ("Super admin".equalsIgnoreCase(gymRole)) {
                            role = "ROLE_GYM_SUPER_ADMIN";
                        } else if ("Admin".equalsIgnoreCase(gymRole)) {
                            role = "ROLE_GYM_ADMIN";
                        }
                    }

                    return new AdminUserResponse(
                            profile.getUserId(),
                            fullName.trim(),
                            phoneNumber,
                            profile.getEmail(),
                            userStatus,
                            subscriptionStatus,
                            role,
                            gymName,
                            gymId,
                            resolvePaymentMethod(sub, detectedPaymentMethods.get(profile.getUserId()))
                    );
                })
                .collect(Collectors.toList());
    }

    private static final java.util.Set<String> SUPPORTED_PAYMENT_METHODS = java.util.Set.of(
            "BIRBANK_BOL_ODE", "ABB_BNPL");

    /**
     * Admin-facing payment method. Only ABB BNPL and Birbank - Böl ödə are tracked.
     * A manual assign-time value wins; otherwise the purchase rail is mapped, and the
     * latest SUCCESS payment is used as a last resort.
     */
    private String resolvePaymentMethod(
            az.fitnest.order.grpc.ActiveSubscriptionResponse subscription,
            String detectedPaymentMethod) {
        if (subscription == null || subscription.getPackageId() <= 0) {
            return null;
        }
        String manual = normalizePaymentMethod(subscription.getPaymentMethod());
        if (manual != null && SUPPORTED_PAYMENT_METHODS.contains(manual)) {
            return manual;
        }
        String provider = normalizePaymentMethod(subscription.getPaymentProvider());
        if ("ABB_BNPL".equals(provider)) {
            return "ABB_BNPL";
        }
        if ("KAPITAL_BOL_ODE".equals(provider) || "BIRBANK_BOL_ODE".equals(provider)) {
            return "BIRBANK_BOL_ODE";
        }
        String detected = normalizePaymentMethod(detectedPaymentMethod);
        return (detected != null && SUPPORTED_PAYMENT_METHODS.contains(detected)) ? detected : null;
    }

    private String normalizePaymentMethod(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toUpperCase(java.util.Locale.ROOT);
    }

    @Override
    // sync: concurrent misses wait for one computation instead of each running the eight lookups.
    @Cacheable(value = "user-statistics", key = "'all'", sync = true)
    public UserStatisticsResponse getUserStatistics() {
        // Same people as the list, which also shows customers who have not finished signup.
        // A failed lookup fails the call: counting every profile instead would include the team.
        final java.util.Set<Long> roleUserIdSet = customerDirectory.customerIds();
        long totalUsers = roleUserIdSet.size();

        long usersWithLast7Days = 0;
        long finishedSubscriptions = 0;
        long activeSubscriptions = 0;
        long frozenSubscriptions = 0;
        long activeOrFrozenSubscriptions = 0;

        if (!roleUserIdSet.isEmpty()) {
            // The four status lookups are independent: run them concurrently on the shared
            // gRPC pool. Each future degrades to an empty list on failure, so a single
            // failing status does not wipe out the remaining statistics.
            java.util.concurrent.CompletableFuture<List<Long>> last7DaysFuture =
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> safeFilteredUserIds("LAST_7_DAYS"), grpcExecutor);
            java.util.concurrent.CompletableFuture<List<Long>> finishedFuture =
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> safeFilteredUserIds("FINISHED"), grpcExecutor);
            java.util.concurrent.CompletableFuture<List<Long>> activeFuture =
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> safeFilteredUserIds("ACTIVE"), grpcExecutor);
            java.util.concurrent.CompletableFuture<List<Long>> frozenFuture =
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> safeFilteredUserIds("FROZEN"), grpcExecutor);

            usersWithLast7Days = intersect(last7DaysFuture.join(), roleUserIdSet).size();
            finishedSubscriptions = intersect(finishedFuture.join(), roleUserIdSet).size();

            final java.util.Set<Long> activeUserIds = intersect(activeFuture.join(), roleUserIdSet);
            final java.util.Set<Long> frozenUserIds = intersect(frozenFuture.join(), roleUserIdSet);
            activeSubscriptions = activeUserIds.size();
            frozenSubscriptions = frozenUserIds.size();
            activeOrFrozenSubscriptions = unionSize(activeUserIds, frozenUserIds);
        }

        return UserStatisticsResponse.builder()
                .totalUsers(totalUsers)
                .usersWithLast7Days(usersWithLast7Days)
                .finishedSubscriptions(finishedSubscriptions)
                .activeSubscriptions(activeSubscriptions)
                .frozenSubscriptions(frozenSubscriptions)
                .activeOrFrozenSubscriptions(activeOrFrozenSubscriptions)
                .build();
    }

    @Override
    @CacheEvict(value = {
            "user-statistics",
            "admin-users",
            "admin-customers",
            "admin-customers-summary",
            "customer-ids",
            "dashboard-v2-summary",
            "dashboard-v2-customers"
    }, allEntries = true)
    public void invalidateListCaches() {
        log.info("Invalidated admin user-statistics, admin-users, and dashboard-v2 caches");
    }

    /** Fetches filtered user ids, degrading to an empty list instead of failing the whole statistics call. */
    private List<Long> safeFilteredUserIds(String subscriptionStatus) {
        try {
            return orderGrpcClient.getFilteredUserIds(null, null, subscriptionStatus, null);
        } catch (Exception e) {
            log.warn("Failed to fetch {} subscription user ids from order-backend", subscriptionStatus, e);
            return List.of();
        }
    }

    /** Distinct ids present in both {@code ids} and {@code allowed}, in O(ids.size()). */
    private static java.util.Set<Long> intersect(List<Long> ids, java.util.Set<Long> allowed) {
        if (ids == null || ids.isEmpty()) {
            return java.util.Collections.emptySet();
        }
        java.util.Set<Long> matched = new java.util.HashSet<>(ids.size());
        for (Long id : ids) {
            if (allowed.contains(id)) {
                matched.add(id);
            }
        }
        return matched;
    }

    /** Size of the distinct union of two id sets, in O(a.size() + b.size()). */
    private static long unionSize(java.util.Set<Long> a, java.util.Set<Long> b) {
        if (b.isEmpty()) {
            return a.size();
        }
        java.util.Set<Long> union = new java.util.HashSet<>(a);
        union.addAll(b);
        return union.size();
    }

    private record NoName(Long userId) implements UserProfileRepository.UserIdNameProjection {
        @Override public Long getUserId() { return userId; }
        @Override public String getFirstName() { return null; }
        @Override public String getLastName() { return null; }
    }

    private static String fullName(UserProfileRepository.UserIdNameProjection p) {
        return ((p.getFirstName() != null ? p.getFirstName() : "") + " " + (p.getLastName() != null ? p.getLastName() : "")).trim();
    }

    /** Makes {@code %}, {@code _} and {@code \} in a search literal for the repository's LIKE ... ESCAPE '\' queries. */
    public static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private List<UserProfileRepository.UserIdNameProjection> fetchNamesInBatches(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<UserProfileRepository.UserIdNameProjection> result = new ArrayList<>();
        int batchSize = 1000;
        for (int i = 0; i < userIds.size(); i += batchSize) {
            List<Long> batch = userIds.subList(i, Math.min(i + batchSize, userIds.size()));
            result.addAll(userProfileRepository.findNamesByUserIds(batch));
        }
        return result;
    }

    private static final String PENDING_REGISTRATION = "PENDING_REGISTRATION";

    /** {@code ordered} filtered to {@code allowed}, keeping its order (order's finish-date sort). */
    private static List<Long> intersectKeepingOrder(List<Long> ordered, List<Long> allowed) {
        java.util.Set<Long> keep = new java.util.HashSet<>(allowed);
        return ordered.stream().filter(keep::contains).toList();
    }

    private List<Long> intersect(List<Long> list1, List<Long> list2) {
        if (list1 == null)
            return list2;
        if (list2 == null)
            return list1;
        List<Long> mutable = new ArrayList<>(list1);
        mutable.retainAll(new java.util.HashSet<>(list2)); // a List argument makes this O(n·m)
        return mutable;
    }
}
