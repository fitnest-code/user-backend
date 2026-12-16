package az.fitnest.user.dto.dashboard;

import java.time.LocalDateTime;
import java.util.List;

/** Dates are Baku local time. */
public record DashboardSubscriptionRow(
        Long subscriptionId,
        Long userId,
        String fullName,
        String phone,
        String platform,
        LocalDateTime registeredAt,
        Long packageId,
        String packageName,
        Integer durationMonths,
        String paymentProvider,
        /** Null when no payment belongs to it, as with one an admin assigned. */
        String paymentMethod,
        /** When it was paid, or when it started if there was no payment. */
        LocalDateTime purchasedAt,
        LocalDateTime endAt,
        String status,
        long entryCount
) {
    /** The first tab is every plan together, with a null id. */
    public record Summary(List<Tab> tabs) {}

    public record Tab(Long packageId, String packageName, long activeCount, long newLast7Days) {}

    public DashboardSubscriptionRow with(String newPlatform, long entries) {
        return new DashboardSubscriptionRow(subscriptionId, userId, fullName, phone, newPlatform, registeredAt,
                packageId, packageName, durationMonths, paymentProvider, paymentMethod, purchasedAt, endAt, status, entries);
    }
}
