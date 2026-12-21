package az.fitnest.user.client.dashboard;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The parts of the sibling services' dashboard responses that the summary needs. */
public final class DashboardSources {

    private DashboardSources() {
    }

    public record Income(double totalIncome, double previousIncome, Double incomeDeltaPct, double paidAmount,
                         double refundAmount, long refundCount, long previousRefundCount,
                         long pendingRefundCount, double pendingRefundAmount, double pendingBnplAmount,
                         List<Double> sparkline, List<Double> refundSparkline, Map<Long, Double> incomeByPackage) {}

    /** Dates in all records are Baku local time. */
    public record PaymentRecord(Long paymentId, String orderId, LocalDateTime paidAt, Long userId, Long packageId,
                                Long optionId, String provider, double amount, double coinsUsed, boolean campaign,
                                boolean transferPending,
                                /** Null from a payment-backend older than these two fields. */
                                String campaignId, String paymentType) {}

    public record CampaignName(String campaignId, String name) {}

    public record RefundRecord(Long refundId, LocalDateTime initiatedAt, LocalDateTime bankConfirmedAt, double amount,
                               String type, String bankStatus, Long initiatedBy, boolean fitcoinReversed,
                               PaymentRecord payment) {}

    public record SubscriptionRecord(Long subscriptionId, Long userId, Long packageId, String packageName,
                                     Integer durationMonths, String status, LocalDateTime startAt, LocalDateTime endAt,
                                     String paymentMethod, String paymentProvider, String paymentOrderId) {}

    public record PlanOption(Long optionId, Long packageId, String packageName, Integer durationMonths) {}

    public record GymEntry(Long userId, LocalDateTime scannedAt, double amount) {}

    public record Obligations(double totalObligation, double previousObligation, Double obligationDeltaPct,
                              List<GymObligation> gyms, List<Double> sparkline) {}

    public record GymObligation(Long gymId, String gymName, long qrCount, double amount) {}

    public record Subscriptions(long activeCount, long frozenCount, long endedInPeriod, long renewedInPeriod,
                                long last7DaysCount, Double activeDeltaPct, List<Double> sparkline,
                                Long activeDelta, List<Double> activeSparkline,
                                long frozenDelta, List<Double> frozenSparkline,
                                long endedDelta, List<Double> endedSparkline,
                                long renewedDelta, List<Double> renewedSparkline,
                                List<PackageCard> packageCards,
                                /** Null from an order-backend older than this field. */
                                List<Double> expiringSparkline) {}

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

    public record DurationCount(int months, long count) {}

    public record HomeGymCount(Long gymId, long count) {}
}
