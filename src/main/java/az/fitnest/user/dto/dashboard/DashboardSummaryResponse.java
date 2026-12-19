package az.fitnest.user.dto.dashboard;

import java.util.List;

/**
 * Full admin home dashboard payload shaped for the Maliyyə / Müştərilər / Abunəliklər / QR mockups.
 * A change is null when there is nothing to compare with. Graphs have one value per day and end on
 * {@code dateTo}; those whose history is only recorded since recently start later than {@code dateFrom}.
 */
public record DashboardSummaryResponse(
        DashboardFinanceBlock finance,
        DashboardCustomersBlock customers,
        DashboardSubscriptionsBlock subscriptions,
        /** Every plan together. */
        DashboardPackagesTotalBlock packagesTotal,
        List<DashboardPackageCardBlock> packageCards,
        DashboardQrBlock qr,
        List<DashboardTopGymBlock> topGyms,
        /** Sources that failed; the numbers that depend on them are zero or null. */
        List<String> blockErrors,
        String dateFrom,
        String dateTo
) {
    public record DashboardFinanceBlock(
            /** Net of confirmed refunds. */
            double totalIncome,
            Double incomeDeltaPct,
            DashboardRefundsBlock refunds,
            double totalObligation,
            Double obligationDeltaPct,
            /** Part of the obligation, for information: visits of customers who got their money back. */
            double obligationFromRefundedCustomers,
            DashboardNetRemainder netRemainder,
            Double netDeltaPct,
            /** Instalment payments whose bank transfer is not recorded; not in the income. */
            double pendingBnplAmount,
            /** The largest obligations only. */
            List<DashboardGymRow> obligationGyms,
            List<Double> incomeSparkline,
            List<Double> obligationSparkline,
            List<Double> netSparkline
    ) {}

    /** Refunds the bank confirmed in the period. */
    public record DashboardRefundsBlock(
            double amount,
            long count,
            long deltaCount,
            /** Share of what was paid, or null when nothing was. */
            Double refundRatePct,
            /** Started but not confirmed, so in no other number. */
            DashboardPendingRefunds pending,
            List<Double> sparkline
    ) {}

    public record DashboardPendingRefunds(long count, double amount) {}

    /** paidAmount - refundAmount = revenue; revenue - gymObligation = value. */
    public record DashboardNetRemainder(
            double paidAmount, double refundAmount, double revenue, double gymObligation, double value) {}

    public record DashboardGymRow(Long gymId, String gymName, long qrCount, long primaryGymSelectors, double amount) {}

    public record DashboardCustomersBlock(
            long totalCustomers,
            Double totalDeltaPct,
            List<Double> totalSparkline,
            /** Customers whose subscription is valid right now; frozen ones are counted apart. */
            long activeSubscriptions,
            Long activeDelta,
            List<Double> activeSparkline,
            /** Share of the period's new customers who also paid in it; null when nobody registered. */
            Double conversionPct,
            /** In percentage points. */
            Double conversionDeltaPp,
            /** The conversion's two steps: who registered in the period, and who of them paid in it. Null without data. */
            Long registeredCount,
            Double registeredDeltaPct,
            Long paidCount,
            Double paidDeltaPct,
            /** Per day: registrations, and those registrants' first payment. */
            List<Double> registeredSparkline,
            List<Double> paidSparkline
    ) {}

    public record DashboardSubscriptionsBlock(
            long startedInPeriod,
            Double startedDeltaPct,
            List<Double> startedSparkline,
            long last7DaysCount,
            long frozenCount,
            long frozenDelta,
            List<Double> frozenSparkline,
            long endedInPeriod,
            long endedDelta,
            List<Double> endedSparkline,
            long renewedInPeriod,
            long renewedDelta,
            List<Double> renewedSparkline,
            List<Double> expiringSparkline
    ) {}

    public record DashboardPackageCardBlock(
            Long packageId,
            String packageName,
            long activeCount,
            Long activeDelta,
            long frozenCount,
            long last7DaysCount,
            long endingIn30DaysCount,
            double sharePct,
            List<DurationCount> byDuration,
            /** Null when the income could not be loaded. */
            Double revenue
    ) {}

    /** The share is of the active subscriptions in the same block. */
    public record DurationCount(int months, long count, double share) {}

    public record DashboardPackagesTotalBlock(
            long activeCount,
            Long delta,
            List<DurationCount> byDuration,
            long newLast7Days,
            long endingIn30Days,
            /** Null when the income could not be loaded. */
            Double revenue
    ) {}

    public record DashboardQrBlock(
            long totalScans,
            Double totalDeltaPct,
            List<Double> sparkline,
            DashboardAppQrBlock light,
            DashboardAppQrBlock dark
    ) {}

    /** App download QR: all-time total, and what is recorded for the period. */
    public record DashboardAppQrBlock(long total, long inPeriod, Double deltaPct, List<Double> sparkline) {}

    public record DashboardTopGymBlock(
            Long gymId,
            String gymName,
            String category,
            /** For example "Silver+": this plan and every higher one. */
            String packages,
            long qrCount,
            long uniqueCustomers,
            long primaryGymSelectors,
            double amount,
            Double trendPct
    ) {}
}
