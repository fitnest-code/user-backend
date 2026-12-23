package az.fitnest.user.repository;

import az.fitnest.user.model.entity.UserProfile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserProfileRepository extends JpaRepository<UserProfile, Long> {
    /**
     * Oldest first: a second profile with the same e-mail is a leftover of a login that failed midway.
     * LOWER, not IgnoreCase: that compares with UPPER, where "ı" and "i" are the same letter.
     */
    @Query("SELECT u FROM UserProfile u WHERE LOWER(u.email) = :email ORDER BY u.userId LIMIT 1")
    Optional<UserProfile> findOldestByNormalizedEmail(@Param("email") String email);
    boolean existsByProfileImageUrlAndUserIdNot(String profileImageUrl, Long userId);
    Page<UserProfile> findAllByUserIdIn(List<Long> userIds, Pageable pageable);

    // NOTE: For best performance, ensure there are indexes on firstName, lastName, and email columns.
    // Full name is matched too, so "first last" finds the user.
    @Query("""
        SELECT u FROM UserProfile u
        WHERE (:userId IS NOT NULL AND u.userId = :userId)
           OR LOWER(u.firstName) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
           OR LOWER(u.lastName) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
           OR LOWER(CONCAT(u.firstName, ' ', u.lastName)) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
           OR LOWER(u.email) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
    """)
    Page<UserProfile> searchByQuery(@Param("query") String query, @Param("userId") Long userId, Pageable pageable);

    @Query("""
        SELECT u.userId FROM UserProfile u
        WHERE (:userId IS NOT NULL AND u.userId = :userId)
           OR LOWER(u.firstName) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
           OR LOWER(u.lastName) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
           OR LOWER(CONCAT(u.firstName, ' ', u.lastName)) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
           OR LOWER(u.email) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
    """)
    List<Long> searchIdsByQuery(@Param("query") String query, @Param("userId") Long userId);

    @Query("""
        SELECT u FROM UserProfile u
        WHERE u.userId IN :userIds
           OR (:userId IS NOT NULL AND u.userId = :userId)
           OR LOWER(u.firstName) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
           OR LOWER(u.lastName) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
           OR LOWER(CONCAT(u.firstName, ' ', u.lastName)) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
           OR LOWER(u.email) LIKE LOWER(CONCAT(:query, '%')) ESCAPE '\\'
    """)
    Page<UserProfile> searchByQueryOrUserIds(@Param("query") String query, @Param("userId") Long userId, @Param("userIds") List<Long> userIds, Pageable pageable);

    @Query(value = """
        WITH current_month AS (
            SELECT count(*) AS cnt FROM users 
            WHERE status = 'ACTIVE' AND created_at >= date_trunc('month', CURRENT_DATE)
        ),
        previous_month AS (
            SELECT count(*) AS cnt FROM users 
            WHERE status = 'ACTIVE' 
              AND created_at >= date_trunc('month', CURRENT_DATE - INTERVAL '1 month')
              AND created_at < date_trunc('month', CURRENT_DATE)
        )
        SELECT 
            (SELECT cnt FROM current_month) AS currentTotal,
            CASE WHEN (SELECT cnt FROM previous_month) = 0 THEN 0.0
                 ELSE ((SELECT cnt FROM current_month) - (SELECT cnt FROM previous_month))::numeric / (SELECT cnt FROM previous_month) * 100.0
            END AS percentageChange
        """, nativeQuery = true)
    KpiProjection getActiveCustomersKpi();

    interface KpiProjection {
        Long getCurrentTotal();
        Double getPercentageChange();
    }

    interface UserIdNameProjection {
        Long getUserId();
        String getFirstName();
        String getLastName();
    }

    @Query("SELECT u.userId as userId, u.firstName as firstName, u.lastName as lastName FROM UserProfile u WHERE u.userId IN :userIds")
    List<UserIdNameProjection> findNamesByUserIds(@Param("userIds") List<Long> userIds);

    /** Folded (Azerbaijani-safe) prefix match on first name, last name or "first last"; :query must be folded and LIKE-escaped. */
    @Query(value = """
        SELECT user_id FROM user_profiles
        WHERE translate(lower(first_name), 'ıəöüşçğİ', 'ieouscgi') LIKE :query || '%' ESCAPE '\\'
           OR translate(lower(last_name), 'ıəöüşçğİ', 'ieouscgi') LIKE :query || '%' ESCAPE '\\'
           OR translate(lower(coalesce(first_name, '') || ' ' || coalesce(last_name, '')), 'ıəöüşçğİ', 'ieouscgi') LIKE :query || '%' ESCAPE '\\'
        LIMIT :lim
        """, nativeQuery = true)
    List<Long> searchIdsByFoldedName(@Param("query") String query, @Param("lim") int limit);
}
