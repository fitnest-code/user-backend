package az.fitnest.user.dto.admin;

import java.util.List;

/**
 * The customers page cards: today's counts and one value per day for the last {@code days} days,
 * ending today. A trend is empty when its source did not answer; the counts still come through.
 */
public record CustomersSummaryResponse(
        long total,
        long last7Days,
        long finished,
        long active,
        long frozen,
        /** Customers whose account is still PENDING_REGISTRATION. */
        long pendingRegistration,
        Trends trends,
        String dateFrom,
        String dateTo
) {
    /**
     * total, active, frozen and last7Days are counts at each day's end; finished is how many
     * subscriptions ended that day.
     */
    public record Trends(List<Double> total, List<Double> last7Days, List<Double> finished,
                         List<Double> active, List<Double> frozen) {}
}
