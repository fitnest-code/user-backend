package az.fitnest.user.service;

import az.fitnest.user.dto.PaginatedResponse;
import az.fitnest.user.dto.response.AdminUserResponse;
import az.fitnest.user.dto.response.UserStatisticsResponse;
import org.springframework.data.domain.Pageable;

public interface AdminUserService {
    PaginatedResponse<AdminUserResponse> getAllUsers(Pageable pageable, Long packageId, Integer packageDuration, String subscriptionStatus, String sort, String search, java.util.List<String> roles,
            java.time.LocalDate registrationFrom, java.time.LocalDate registrationTo);

    /**
     * One page of users under the list filters (plan, duration, subscription status, roles, registration
     * dates, search, sort), each page turned into rows by {@code toRows}: filters, paging and totals live here once.
     */
    <T> PaginatedResponse<T> pageUsers(Pageable pageable, Long packageId, Integer packageDuration, String subscriptionStatus, String sort, String search, java.util.List<String> roles,
            java.time.LocalDate registrationFrom, java.time.LocalDate registrationTo,
            java.util.function.Function<java.util.List<az.fitnest.user.model.entity.UserProfile>, java.util.List<T>> toRows);
    UserStatisticsResponse getUserStatistics();
    /** Drop list/statistics caches so freeze counts refresh immediately after admin actions. */
    void invalidateListCaches();
    az.fitnest.user.dto.response.AdminUserDetailResponse getUserDetail(Long userId);
}
