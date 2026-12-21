package az.fitnest.user.dto.dashboard;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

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
        /** Campaign, FitCoin and instalment transfer remarks, or null. Kept for the CSV and older admins. */
        String discountNote,
        boolean transferPending,
        String status,
        /** FitCoins spent on this payment, 0 when none. */
        double coinsUsed,
        /** The pricing campaign the price came from, or null. */
        String campaignName,
        /** How it was paid within the provider, for example GOOGLE_PAY; null when unknown. */
        String paymentType
) {
    public record Summary(
            long count,
            double paidAmount,
            double refundAmount,
            /** Equals the income card when nothing but the period is filtered. */
            double netRevenue,
            /** Not part of the net revenue. */
            double pendingBnplAmount,
            /** One value per day of the period, oldest first; the cards' trend lines. */
            List<Double> countSparkline,
            List<Double> paidSparkline,
            List<Double> refundSparkline,
            List<Double> netSparkline,
            List<Double> pendingSparkline,
            /** The period's last day, which the sparklines end on. */
            LocalDate dateTo
    ) {}
}
