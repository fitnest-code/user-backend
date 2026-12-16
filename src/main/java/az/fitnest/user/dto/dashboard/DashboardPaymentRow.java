package az.fitnest.user.dto.dashboard;

import java.time.LocalDateTime;

/** Dates are Baku local time. */
public record DashboardPaymentRow(
        Long paymentId,
        LocalDateTime paidAt,
        Long userId,
        String fullName,
        String phone,
        Long packageId,
        String packageName,
        Integer durationMonths,
        String paymentProvider,
        /** For example "Epoint + FitCoin". */
        String paymentMethod,
        /** What the bank took, after all discounts. */
        double amount,
        /** Campaign, FitCoin and instalment transfer remarks, or null. */
        String discountNote,
        boolean transferPending,
        String status
) {
    public record Summary(
            long count,
            double paidAmount,
            double refundAmount,
            /** Equals the income card when nothing but the period is filtered. */
            double netRevenue,
            /** Not part of the net revenue. */
            double pendingBnplAmount
    ) {}
}
