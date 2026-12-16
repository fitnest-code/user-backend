package az.fitnest.user.dto.dashboard;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Dates are Baku local time. */
public record DashboardRefundRow(
        Long refundId,
        LocalDateTime initiatedAt,
        LocalDateTime bankConfirmedAt,
        Long originalPaymentId,
        LocalDateTime originalPaidAt,
        Long userId,
        String fullName,
        String phone,
        Long packageId,
        String packageName,
        Integer durationMonths,
        String paymentProvider,
        String paymentMethod,
        double originalAmount,
        double refundedAmount,
        /** FULL, PARTIAL or REVERSAL (all of it, on the day of the payment). */
        String type,
        Long initiatedById,
        /** Null for the bank itself and for refunds made before this was recorded. */
        String initiatedBy,
        /** SUCCESS, PENDING, FAILED or BANK_NEGOTIATION. */
        String bankStatus,
        /** CANCELLED, CONTINUES, PENDING_CANCEL, or null when the subscription was not found. */
        String subscriptionEffect,
        boolean fitcoinReversed,
        Usage usageBeforeRefund,
        /** What the gyms still get for the visits before the refund. */
        double gymObligationRemaining
) {
    public record Usage(Long daysSinceStart, long visitCount) {}

    public record Summary(
            long count,
            double amount,
            /** Share of what was paid in the period, or null when nothing was. */
            Double refundRatePct,
            Double avgDaysPurchaseToRefund,
            Pending pending,
            List<MethodTotal> byPaymentMethod,
            /** Per bank status, whatever status is selected. */
            Map<String, Long> bankStatusCounts
    ) {}

    public record Pending(long count, double amount) {}

    public record MethodTotal(String paymentMethod, long count, double amount) {}
}
