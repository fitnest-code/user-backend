package az.fitnest.user.client.dashboard;

import az.fitnest.user.dto.dashboard.DashboardSummaryResponse.DurationCount;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** The parts of the sibling services' dashboard responses that the summary needs. */
public final class DashboardSources {

    private DashboardSources() {
    }

    public record Income(double totalIncome, double previousIncome, Double incomeDeltaPct, double refundAmount,
                         double pendingBnplAmount, List<Double> sparkline, Map<Long, Double> incomeByPackage) {}

    public record Obligations(double totalObligation, double previousObligation, Double obligationDeltaPct,
                              List<GymObligation> gyms, List<Double> sparkline) {}

    public record GymObligation(Long gymId, String gymName, long qrCount, double amount) {}

    public record Subscriptions(long activeCount, long frozenCount, long endedInPeriod, long renewedInPeriod,
                                long last7DaysCount, Double activeDeltaPct, List<Double> sparkline,
                                Long activeDelta, List<Double> activeSparkline,
                                long frozenDelta, List<Double> frozenSparkline,
                                long endedDelta, List<Double> endedSparkline,
                                long renewedDelta, List<Double> renewedSparkline,
                                List<PackageCard> packageCards) {}

    /** In tier order, lowest first. */
    public record PackageCard(Long packageId, String packageName, long activeCount, long frozenCount,
                              long last7DaysCount, long endingIn30DaysCount, double sharePct,
                              Long activeDelta, List<DurationCount> durations) {}

    public record QrScans(long totalScans, Double percentageChange, List<Double> sparkline,
                          AppQrScans light, AppQrScans dark) {}

    public record AppQrScans(long total, long inPeriod, Double deltaPct, List<Double> sparkline) {}

    public record TopGyms(List<TopGym> gyms) {}

    public record TopGym(Long gymId, String gymName, String category, Set<Long> packageIds, long qrCount,
                         long uniqueCustomers, double amount, Double trendPct) {}

    public record HomeGymCount(Long gymId, long count) {}
}
