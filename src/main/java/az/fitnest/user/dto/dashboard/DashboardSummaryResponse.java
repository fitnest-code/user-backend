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
        List<DashboardPackageCardBlock> packageCards,
        DashboardQrBlock qr,
        List<DashboardTopGymBlock> topGyms,
        /** Sources that failed; the numbers that depend on them are zero or null. */
        List<String> blockErrors,
        String dateFrom,
        String dateTo
) {
    public record DashboardFinanceBlock(
            double totalIncome,
            Double incomeDeltaPct,
            double totalObligation,
            Double obligationDeltaPct,
            double netBalance,
            Double netDeltaPct,
            double marginPct,
            double refundAmount,
            double pendingBnplAmount,
            /** The largest obligations only. */
            List<DashboardGymRow> obligationGyms,
            List<Double> incomeSparkline,
            List<Double> obligationSparkline,
            List<Double> netSparkline
    ) {}

    public record DashboardGymRow(Long gymId, String gymName, long qrCount, long primaryGymSelectors, double amount) {}

    public record DashboardCustomersBlock(
            long totalCustomers,
            Double totalDeltaPct,
            List<Double> totalSparkline,
            /** Customers with an active or frozen subscription. */
            long activeCustomers,
            Double activeDeltaPct,
            long newRegistrations,
            Double newDeltaPct,
            List<Double> newSparkline,
            /** Active customers as a share of all customers. */
            double conversionPct,
            /** In percentage points. */
            Double conversionDeltaPp
    ) {}

    public record DashboardSubscriptionsBlock(
            long startedInPeriod,
            Double startedDeltaPct,
            List<Double> startedSparkline,
            long last7DaysCount,
            long activeCount,
            Long activeDelta,
            List<Double> activeSparkline,
            long frozenCount,
            long frozenDelta,
            List<Double> frozenSparkline,
            long endedInPeriod,
            long endedDelta,
            List<Double> endedSparkline,
            long renewedInPeriod,
            long renewedDelta,
            List<Double> renewedSparkline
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
            List<DurationCount> durations,
            /** Null when the income could not be loaded. */
            Double revenue
    ) {}

    public record DurationCount(int months, long count) {}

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
