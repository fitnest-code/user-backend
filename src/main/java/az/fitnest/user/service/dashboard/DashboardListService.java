package az.fitnest.user.service.dashboard;

import az.fitnest.user.client.dashboard.DashboardSiblingClient;
import az.fitnest.user.client.dashboard.DashboardSources.CampaignName;
import az.fitnest.user.client.dashboard.DashboardSources.GymEntry;
import az.fitnest.user.client.dashboard.DashboardSources.PaymentRecord;
import az.fitnest.user.client.dashboard.DashboardSources.PlanOption;
import az.fitnest.user.client.dashboard.DashboardSources.RefundRecord;
import az.fitnest.user.client.dashboard.DashboardSources.SubscriptionRecord;
import az.fitnest.user.dto.dashboard.DashboardNewRegistrations;
import az.fitnest.user.dto.dashboard.DashboardPage;
import az.fitnest.user.dto.dashboard.DashboardPaymentRow;
import az.fitnest.user.dto.dashboard.DashboardRefundRow;
import az.fitnest.user.dto.dashboard.DashboardSubscriptionRow;
import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import az.fitnest.user.service.CustomerDirectory;
import az.fitnest.user.service.dashboard.DashboardPeople.Person;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The lists behind the dashboard cards. The owning services answer with ids and amounts; names, plans, search and
 * order are added here, because no single service knows them all.
 * shortcut: a period is filtered and sorted in memory, page it in the owning service when it holds over 10 000 rows.
 */
@Service
@RequiredArgsConstructor
public class DashboardListService {

    private static final ZoneId BAKU = ZoneId.of("Asia/Baku");
    private static final Set<String> RUNNING = Set.of("ACTIVE", "FROZEN");
    private static final Map<String, String> PROVIDER_NAMES = Map.of(
            "EPOINT", "Epoint",
            "ABB", "ABB",
            "BOB", "Bank of Baku",
            "KAPITAL", "Kapital Bank",
            "ABB_BNPL", "ABB hissə-hissə",
            "KAPITAL_BOL_ODE", "Birbank Böl Ödə",
            "BIRBANK_BOL_ODE", "Birbank Böl Ödə",
            "COIN", "FitCoin");

    private final DashboardSiblingClient siblingClient;
    private final CustomerDirectory customerDirectory;
    private final IdentityAnalyticsGrpcClient identityAnalyticsClient;
    private final DashboardPeople people;

    /** An empty or null filter lets everything through. {@code text} looks in ids, name and phone. */
    public record PaymentFilter(List<String> providers, List<Long> packageIds, List<Integer> durations,
                                String platform, String text) {}

    public record RefundFilter(String bankStatus, List<String> types, List<String> providers, List<Long> packageIds,
                               List<Long> adminUserIds, boolean onlyAfterVisits, String text) {}

    public DashboardNewRegistrations newRegistrations(LocalDate from, LocalDate to) {
        Set<Long> customers = customerDirectory.customerIds();
        long count = identityAnalyticsClient.getRegistrations(from, to).stream()
                .filter(registration -> customers.contains(registration.getUserId()))
                .count();
        return new DashboardNewRegistrations(count, from, to);
    }

    // ------------------------------------------------------------ payments

    public DashboardPage<DashboardPaymentRow, DashboardPaymentRow.Summary> payments(
            LocalDate from, LocalDate to, PaymentFilter filter, String sort, int page, int size) {
        Payments found = findPayments(from, to, filter, sort);
        return DashboardPage.of(found.rows, page, size, found.summary);
    }

    /** {@code ids}: only these payments (the rows ticked in the admin); null or empty for every match. */
    public String paymentsCsv(LocalDate from, LocalDate to, PaymentFilter filter, String sort, Collection<Long> ids) {
        return Csv.of(
                List.of("Ödəniş ID", "Tarix", "Müştəri ID", "Ad", "Telefon", "Paket", "Müddət (ay)", "Ödəniş üsulu",
                        "Məbləğ", "FitCoin", "Kampaniya", "Qeyd"),
                findPayments(from, to, filter, sort).rows.stream()
                        .filter(p -> ids == null || ids.isEmpty() || ids.contains(p.paymentId())).map(p -> Csv.row(
                        p.paymentId(), p.paidAt(), p.userId(), p.fullName(), p.phone(), p.packageName(),
                        p.durationMonths(), p.paymentMethod(), p.amount(), p.coinsUsed() > 0 ? p.coinsUsed() : null,
                        p.campaignName(), p.discountNote())));
    }

    private record Payments(List<DashboardPaymentRow> rows, DashboardPaymentRow.Summary summary) {}

    private Payments findPayments(LocalDate from, LocalDate to, PaymentFilter filter, String sort) {
        Set<Long> team = customerDirectory.teamIds();
        Map<Long, PlanOption> plans = planOptions();
        List<PaymentRecord> payments = siblingClient.fetchPayments(from, to, team);
        List<RefundRecord> refunds = siblingClient.fetchRefunds(from, to, team);
        Set<Long> userIds = Stream.concat(payments.stream(), refunds.stream().map(RefundRecord::payment))
                .map(PaymentRecord::userId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Person> persons = people.find(userIds);
        Map<Long, String> platforms = isBlank(filter.platform) ? Map.of() : people.platforms(userIds);
        Map<String, String> campaigns = payments.stream().anyMatch(PaymentRecord::campaign) ? campaignNames() : Map.of();
        Function<PaymentRecord, DashboardPaymentRow> toRow = payment ->
                paymentRow(payment, persons.getOrDefault(payment.userId(), Person.UNKNOWN), plans, campaigns);

        List<DashboardPaymentRow> rows = payments.stream().map(toRow)
                .filter(row -> matches(row, filter, platforms))
                .sorted(paymentOrder(sort))
                .toList();
        List<RefundRecord> confirmed = refunds.stream()
                .filter(refund -> "SUCCESS".equals(refund.bankStatus()))
                .filter(refund -> matches(toRow.apply(refund.payment()), filter, platforms))
                .toList();
        double refunded = confirmed.stream().mapToDouble(RefundRecord::amount).sum();
        double paid = rows.stream().filter(row -> !row.transferPending()).mapToDouble(DashboardPaymentRow::amount).sum();
        double pending = rows.stream().filter(DashboardPaymentRow::transferPending)
                .mapToDouble(DashboardPaymentRow::amount).sum();

        List<Double> count = perDay(from, to, rows, row -> row.paidAt().toLocalDate(), row -> 1.0);
        List<Double> paidByDay = perDay(from, to, rows.stream().filter(row -> !row.transferPending()).toList(),
                row -> row.paidAt().toLocalDate(), DashboardPaymentRow::amount);
        List<Double> refundByDay = perDay(from, to, confirmed, DashboardListService::refundDay, RefundRecord::amount);
        List<Double> pendingByDay = perDay(from, to, rows.stream().filter(DashboardPaymentRow::transferPending).toList(),
                row -> row.paidAt().toLocalDate(), DashboardPaymentRow::amount);
        List<Double> netByDay = new ArrayList<>();
        for (int i = 0; i < paidByDay.size(); i++) {
            netByDay.add(paidByDay.get(i) - refundByDay.get(i));
        }
        return new Payments(rows, new DashboardPaymentRow.Summary(rows.size(), paid, refunded, paid - refunded, pending,
                count, paidByDay, refundByDay, netByDay, pendingByDay, to));
    }

    /** The day a refund counts on: the bank's confirmation, or its start until then (as the income card). */
    private static LocalDate refundDay(RefundRecord refund) {
        return (refund.bankConfirmedAt() != null ? refund.bankConfirmedAt() : refund.initiatedAt()).toLocalDate();
    }

    /** The sum of {@code value} per day from {@code from} to {@code to}; items outside the period are left out. */
    private static <T> List<Double> perDay(LocalDate from, LocalDate to, List<T> items,
                                           Function<T, LocalDate> day, ToDoubleFunction<T> value) {
        Map<LocalDate, Double> byDay = new LinkedHashMap<>();
        for (T item : items) {
            LocalDate d = day.apply(item);
            if (d != null && !d.isBefore(from) && !d.isAfter(to)) {
                byDay.merge(d, value.applyAsDouble(item), Double::sum);
            }
        }
        return from.datesUntil(to.plusDays(1)).map(d -> byDay.getOrDefault(d, 0.0)).toList();
    }

    private static boolean matches(DashboardPaymentRow row, PaymentFilter filter, Map<Long, String> platforms) {
        return in(filter.providers, row.paymentProvider())
                && in(filter.packageIds, row.packageId())
                && in(filter.durations, row.durationMonths())
                && (isBlank(filter.platform) || filter.platform.equalsIgnoreCase(platforms.get(row.userId())))
                && contains(filter.text, row.paymentId(), row.userId(), row.fullName(), row.phone());
    }

    private static Comparator<DashboardPaymentRow> paymentOrder(String sort) {
        return order(sort, Map.of(
                "paidAt", Comparator.comparing(DashboardPaymentRow::paidAt),
                "amount", Comparator.comparing(DashboardPaymentRow::amount)), "paidAt_desc");
    }

    private static DashboardPaymentRow paymentRow(PaymentRecord payment, Person person, Map<Long, PlanOption> plans,
                                                  Map<String, String> campaigns) {
        PlanOption plan = plans.get(payment.optionId());
        List<String> notes = new ArrayList<>();
        if (payment.campaign()) {
            notes.add("Kampaniya qiyməti");
        }
        if (payment.coinsUsed() > 0) {
            notes.add(Csv.number(payment.coinsUsed()) + " FitCoin");
        }
        if (payment.transferPending()) {
            notes.add("köçürmə gözlənilir");
        }
        return new DashboardPaymentRow(payment.paymentId(), payment.paidAt(), payment.userId(), person.fullName(),
                person.phone(), payment.packageId(), plan == null ? null : plan.packageName(),
                plan == null ? null : plan.durationMonths(), payment.provider(), methodName(payment), payment.amount(),
                notes.isEmpty() ? null : String.join(", ", notes), payment.transferPending(), "SUCCESS",
                payment.coinsUsed(), campaignName(payment, campaigns), payment.paymentType());
    }

    /** The campaign's name; "Kampaniya" when its id is unknown or not sent. */
    private static String campaignName(PaymentRecord payment, Map<String, String> campaigns) {
        if (!payment.campaign()) {
            return null;
        }
        String name = payment.campaignId() == null ? null : campaigns.get(payment.campaignId());
        return name == null ? "Kampaniya" : name;
    }

    private static String methodName(PaymentRecord payment) {
        String name = providerName(payment.provider());
        return payment.coinsUsed() > 0 && !"COIN".equals(payment.provider()) ? name + " + FitCoin" : name;
    }

    private static String providerName(String provider) {
        return provider == null ? null : PROVIDER_NAMES.getOrDefault(provider, provider);
    }

    // ------------------------------------------------------------- refunds

    public DashboardPage<DashboardRefundRow, DashboardRefundRow.Summary> refunds(
            LocalDate from, LocalDate to, RefundFilter filter, String sort, int page, int size) {
        Set<Long> team = customerDirectory.teamIds();
        List<DashboardRefundRow> anyStatus = refundRows(from, to, team).stream()
                .filter(row -> matches(row, filter)).sorted(refundOrder(sort)).toList();
        List<DashboardRefundRow> rows = withStatus(anyStatus, filter);
        double paid = siblingClient.fetchIncomeSummary(from, to, team).paidAmount();
        return DashboardPage.of(rows, page, size, refundSummary(rows, anyStatus, paid));
    }

    /** {@code ids}: only these refunds (the rows ticked in the admin); null or empty for every match. */
    public String refundsCsv(LocalDate from, LocalDate to, RefundFilter filter, String sort, Collection<Long> ids) {
        List<DashboardRefundRow> rows = withStatus(refundRows(from, to, customerDirectory.teamIds()), filter).stream()
                .filter(row -> matches(row, filter))
                .filter(row -> ids == null || ids.isEmpty() || ids.contains(row.refundId()))
                .sorted(refundOrder(sort)).toList();
        return Csv.of(
                List.of("Refund ID", "Başladılıb", "Bank təsdiqi", "Ödəniş ID", "Alış tarixi", "Müştəri ID", "Ad",
                        "Telefon", "Paket", "Müddət (ay)", "Ödəniş üsulu", "Ödəniş məbləği", "Qaytarılan", "Növ",
                        "Kim edib", "Bank statusu", "Abunəlik", "Giriş sayı", "Zala öhdəlik"),
                rows.stream().map(r -> Csv.row(
                        r.refundId(), r.initiatedAt(), r.bankConfirmedAt(), r.originalPaymentId(), r.originalPaidAt(),
                        r.userId(), r.fullName(), r.phone(), r.packageName(), r.durationMonths(), r.paymentMethod(),
                        r.originalAmount(), r.refundedAmount(), r.type(), r.initiatedBy(), r.bankStatus(),
                        r.subscriptionEffect(), r.usageBeforeRefund().visitCount(), r.gymObligationRemaining())));
    }

    /** Part of the period's gym obligation that comes from customers who got their money back. */
    double obligationFromRefunded(LocalDate from, LocalDate to, Set<Long> team) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        return refundDetails(siblingClient.fetchRefunds(from, to, team)).stream()
                .filter(detail -> "SUCCESS".equals(detail.refund.bankStatus()))
                .flatMap(detail -> detail.visits.stream())
                .filter(visit -> !visit.scannedAt().isBefore(start) && visit.scannedAt().isBefore(end))
                .distinct() // two partial refunds of one payment share their visits
                .mapToDouble(GymEntry::amount).sum();
    }

    /** A refund with the subscription it paid for and the visits made until it was started. */
    private record RefundDetail(RefundRecord refund, SubscriptionRecord subscription, List<GymEntry> visits) {}

    private List<RefundDetail> refundDetails(List<RefundRecord> refunds) {
        List<Long> userIds = refunds.stream().map(r -> r.payment().userId()).filter(Objects::nonNull).distinct().toList();
        if (userIds.isEmpty()) {
            return refunds.stream().map(refund -> new RefundDetail(refund, null, List.of())).toList();
        }
        Map<Long, List<SubscriptionRecord>> subscriptions = siblingClient.fetchSubscriptionsOf(userIds).stream()
                .collect(Collectors.groupingBy(SubscriptionRecord::userId));
        Map<Long, List<GymEntry>> entries = siblingClient.fetchEntriesOf(userIds).stream()
                .collect(Collectors.groupingBy(GymEntry::userId));
        return refunds.stream().map(refund -> {
            SubscriptionRecord subscription = paidBy(refund.payment(),
                    subscriptions.getOrDefault(refund.payment().userId(), List.of()));
            List<GymEntry> visits = subscription == null ? List.of()
                    : between(entries.get(refund.payment().userId()), subscription.startAt(), refund.initiatedAt());
            return new RefundDetail(refund, subscription, visits);
        }).toList();
    }

    private List<DashboardRefundRow> refundRows(LocalDate from, LocalDate to, Set<Long> team) {
        List<RefundRecord> refunds = siblingClient.fetchRefunds(from, to, team);
        Map<Long, PlanOption> plans = planOptions();
        Map<Long, Person> persons = people.find(refunds.stream()
                .flatMap(refund -> Stream.of(refund.payment().userId(), refund.initiatedBy()))
                .filter(Objects::nonNull).toList());
        return refundDetails(refunds).stream().map(detail -> refundRow(detail, persons, plans)).toList();
    }

    private static DashboardRefundRow refundRow(
            RefundDetail detail, Map<Long, Person> persons, Map<Long, PlanOption> plans) {
        RefundRecord refund = detail.refund;
        DashboardPaymentRow payment = paymentRow(refund.payment(),
                persons.getOrDefault(refund.payment().userId(), Person.UNKNOWN), plans, Map.of());
        Person admin = persons.get(refund.initiatedBy());
        Long days = detail.subscription == null ? null
                : Math.max(0, ChronoUnit.DAYS.between(detail.subscription.startAt(), refund.initiatedAt()));
        return new DashboardRefundRow(
                refund.refundId(), refund.initiatedAt(), refund.bankConfirmedAt(),
                payment.paymentId(), payment.paidAt(), payment.userId(), payment.fullName(), payment.phone(),
                payment.packageId(), payment.packageName(), payment.durationMonths(),
                payment.paymentProvider(), payment.paymentMethod(), payment.amount(), refund.amount(), refund.type(),
                refund.initiatedBy(), admin == null || admin.fullName().isBlank() ? null : admin.fullName(),
                refund.bankStatus(), effect(refund, detail.subscription), refund.fitcoinReversed(),
                new DashboardRefundRow.Usage(days, detail.visits.size()),
                detail.visits.stream().mapToDouble(GymEntry::amount).sum());
    }

    private static String effect(RefundRecord refund, SubscriptionRecord subscription) {
        if (subscription == null) {
            return null;
        }
        if ("PARTIAL".equals(refund.type()) || "FAILED".equals(refund.bankStatus())) {
            return "CONTINUES";
        }
        if (!RUNNING.contains(subscription.status())) {
            return "CANCELLED";
        }
        return "SUCCESS".equals(refund.bankStatus()) ? "CONTINUES" : "PENDING_CANCEL";
    }

    private static List<DashboardRefundRow> withStatus(List<DashboardRefundRow> rows, RefundFilter filter) {
        return rows.stream()
                .filter(row -> isBlank(filter.bankStatus) || filter.bankStatus.equalsIgnoreCase(row.bankStatus()))
                .toList();
    }

    private static boolean matches(DashboardRefundRow row, RefundFilter filter) {
        return in(filter.types, row.type())
                && in(filter.providers, row.paymentProvider())
                && in(filter.packageIds, row.packageId())
                && in(filter.adminUserIds, row.initiatedById())
                && (!filter.onlyAfterVisits || row.usageBeforeRefund().visitCount() > 0)
                && contains(filter.text, row.refundId(), row.originalPaymentId(), row.userId(), row.fullName(), row.phone());
    }

    private static Comparator<DashboardRefundRow> refundOrder(String sort) {
        return order(sort, Map.of(
                "refundedAt", Comparator.comparing(
                        row -> row.bankConfirmedAt() != null ? row.bankConfirmedAt() : row.initiatedAt()),
                "amount", Comparator.comparing(DashboardRefundRow::refundedAmount)), "refundedAt_desc");
    }

    private static DashboardRefundRow.Summary refundSummary(
            List<DashboardRefundRow> rows, List<DashboardRefundRow> anyStatus, double paid) {
        List<DashboardRefundRow> confirmed = rows.stream().filter(r -> "SUCCESS".equals(r.bankStatus())).toList();
        List<DashboardRefundRow> pending = rows.stream()
                .filter(r -> "PENDING".equals(r.bankStatus()) || "BANK_NEGOTIATION".equals(r.bankStatus())).toList();
        double amount = total(confirmed);
        var days = confirmed.stream().mapToLong(r -> ChronoUnit.DAYS.between(
                r.originalPaidAt().toLocalDate(), r.bankConfirmedAt().toLocalDate())).average();
        Map<String, List<DashboardRefundRow>> byMethod = confirmed.stream().collect(Collectors.groupingBy(
                r -> Objects.toString(providerName(r.paymentProvider()), ""), LinkedHashMap::new, Collectors.toList()));
        return new DashboardRefundRow.Summary(
                confirmed.size(),
                amount,
                refundRate(amount, paid),
                days.isPresent() ? Math.round(days.getAsDouble() * 10) / 10.0 : null,
                new DashboardRefundRow.Pending(pending.size(), total(pending)),
                byMethod.entrySet().stream()
                        .map(e -> new DashboardRefundRow.MethodTotal(e.getKey(), e.getValue().size(), total(e.getValue())))
                        .sorted(Comparator.comparing(DashboardRefundRow.MethodTotal::amount).reversed()).toList(),
                anyStatus.stream().collect(Collectors.groupingBy(DashboardRefundRow::bankStatus, Collectors.counting())));
    }

    /** Also used by the card, so the list never shows another percentage. */
    static Double refundRate(double refunded, double paid) {
        return paid > 0 ? Math.round(refunded / paid * 1000) / 10.0 : null;
    }

    private static double total(List<DashboardRefundRow> rows) {
        return rows.stream().mapToDouble(DashboardRefundRow::refundedAmount).sum();
    }

    // ------------------------------------------------- active subscriptions

    public DashboardPage<DashboardSubscriptionRow, DashboardSubscriptionRow.Summary> activeSubscriptions(
            Long packageId, List<String> providers, String text, String sort, int page, int size) {
        Set<Long> notCustomers = customerDirectory.notCustomerIds();
        List<SubscriptionRecord> current = siblingClient.fetchActiveSubscriptions(notCustomers);
        List<Long> userIds = current.stream().map(SubscriptionRecord::userId).distinct().toList();
        Map<Long, Person> persons = people.find(userIds);
        Map<Long, List<PaymentRecord>> payments = userIds.isEmpty() ? Map.of()
                : siblingClient.fetchPaymentsOf(userIds).stream().collect(Collectors.groupingBy(PaymentRecord::userId));

        List<DashboardSubscriptionRow> rows = current.stream()
                .map(s -> subscriptionRow(s, persons.getOrDefault(s.userId(), Person.UNKNOWN),
                        paymentFor(s, payments.getOrDefault(s.userId(), List.of()))))
                .filter(row -> packageId == null || packageId.equals(row.packageId()))
                .filter(row -> in(providers, row.paymentProvider()))
                .filter(row -> contains(text, row.userId(), row.fullName(), row.phone()))
                .sorted(order(sort, Map.of(
                        "purchasedAt", Comparator.comparing(DashboardSubscriptionRow::purchasedAt),
                        "registeredAt", Comparator.comparing(DashboardSubscriptionRow::registeredAt,
                                Comparator.nullsFirst(Comparator.naturalOrder()))), "purchasedAt_desc"))
                .toList();
        var found = DashboardPage.of(rows, page, size, new DashboardSubscriptionRow.Summary(tabs(notCustomers)));
        return new DashboardPage<>(withPlatformAndEntries(found.content(), current), found.page(), found.size(),
                found.totalElements(), found.totalPages(), found.summary());
    }

    private List<DashboardSubscriptionRow> withPlatformAndEntries(
            List<DashboardSubscriptionRow> rows, List<SubscriptionRecord> current) {
        List<Long> userIds = rows.stream().map(DashboardSubscriptionRow::userId).toList();
        if (userIds.isEmpty()) {
            return rows;
        }
        Map<Long, String> platforms = people.platforms(userIds);
        Map<Long, List<GymEntry>> entries = siblingClient.fetchEntriesOf(userIds).stream()
                .collect(Collectors.groupingBy(GymEntry::userId));
        Map<Long, LocalDateTime> starts = current.stream()
                .collect(Collectors.toMap(SubscriptionRecord::subscriptionId, SubscriptionRecord::startAt));
        return rows.stream().map(row -> row.with(platforms.get(row.userId()), between(
                entries.get(row.userId()), starts.get(row.subscriptionId()), LocalDateTime.now(BAKU)).size())).toList();
    }

    private static DashboardSubscriptionRow subscriptionRow(
            SubscriptionRecord s, Person person, PaymentRecord payment) {
        String provider = payment != null ? payment.provider()
                : s.paymentProvider() != null ? s.paymentProvider() : s.paymentMethod();
        return new DashboardSubscriptionRow(s.subscriptionId(), s.userId(), person.fullName(), person.phone(), null,
                person.registeredAt(), s.packageId(), s.packageName(), s.durationMonths(), provider,
                payment != null ? methodName(payment) : providerName(provider),
                payment != null ? payment.paidAt() : s.startAt(), s.endAt(), s.status(), 0);
    }

    /** "All" first, then every plan on sale, also one nobody has. */
    private List<DashboardSubscriptionRow.Tab> tabs(Set<Long> notCustomers) {
        LocalDate today = LocalDate.now(BAKU);
        List<DashboardSubscriptionRow.Tab> plans = siblingClient.fetchSubscriptionSummary(today, today, notCustomers)
                .packageCards().stream()
                .map(p -> new DashboardSubscriptionRow.Tab(
                        p.packageId(), p.packageName(), p.activeCount(), p.last7DaysCount()))
                .toList();
        List<DashboardSubscriptionRow.Tab> tabs = new ArrayList<>(List.of(new DashboardSubscriptionRow.Tab(null, null,
                plans.stream().mapToLong(DashboardSubscriptionRow.Tab::activeCount).sum(),
                plans.stream().mapToLong(DashboardSubscriptionRow.Tab::newLast7Days).sum())));
        tabs.addAll(plans);
        return tabs;
    }

    // ------------------------------------------------------------- matching

    /** A subscription starts within moments of its payment; older ones do not name it, so the closest one counts. */
    private static final Duration SAME_PURCHASE = Duration.ofDays(1);

    static PaymentRecord paymentFor(SubscriptionRecord subscription, List<PaymentRecord> payments) {
        return payments.stream()
                .filter(payment -> belongTogether(subscription, payment))
                .min(Comparator.comparing(payment -> distance(subscription, payment)))
                .orElse(null);
    }

    static SubscriptionRecord paidBy(PaymentRecord payment, List<SubscriptionRecord> subscriptions) {
        return subscriptions.stream()
                .filter(subscription -> belongTogether(subscription, payment))
                .min(Comparator.comparing(subscription -> distance(subscription, payment)))
                .orElse(null);
    }

    private static boolean belongTogether(SubscriptionRecord subscription, PaymentRecord payment) {
        if (subscription.paymentOrderId() != null) {
            return subscription.paymentOrderId().equals(payment.orderId());
        }
        return Objects.equals(subscription.packageId(), payment.packageId())
                && distance(subscription, payment).compareTo(SAME_PURCHASE) <= 0;
    }

    private static Duration distance(SubscriptionRecord subscription, PaymentRecord payment) {
        return Duration.between(subscription.startAt(), payment.paidAt()).abs();
    }

    private static List<GymEntry> between(List<GymEntry> entries, LocalDateTime from, LocalDateTime to) {
        return entries == null ? List.of() : entries.stream()
                .filter(entry -> !entry.scannedAt().isBefore(from) && !entry.scannedAt().isAfter(to)).toList();
    }

    private Map<String, String> campaignNames() {
        return siblingClient.fetchCampaignNames().stream()
                .filter(campaign -> campaign.campaignId() != null && campaign.name() != null)
                .collect(Collectors.toMap(CampaignName::campaignId, CampaignName::name, (a, b) -> a));
    }

    private Map<Long, PlanOption> planOptions() {
        return siblingClient.fetchPlanOptions().stream().collect(Collectors.toMap(PlanOption::optionId, o -> o));
    }

    private static <T> boolean in(Collection<T> allowed, T value) {
        return allowed == null || allowed.isEmpty() || (value != null && allowed.contains(value));
    }

    private static boolean contains(String text, Object... values) {
        if (isBlank(text)) {
            return true;
        }
        String wanted = fold(text);
        // A phone typed any way ("055 500 12 34", "+994 55 500...") matches on its national digits (+994 or the local 0 dropped).
        String digits = text.replaceAll("[\\s+()-]", "").matches("\\d{3,}")
                ? text.replaceAll("\\D", "").replaceFirst("^(994|0)", "") : null;
        return Stream.of(values).anyMatch(value -> value instanceof Long id
                ? id.toString().equals(wanted)
                : value != null && (fold(value.toString()).contains(wanted)
                        || digits != null && value.toString().replaceAll("\\D", "").contains(digits)));
    }

    /** Lower case without Azerbaijani marks (İ/ı→i, ş→s, ə→e...), so "ilkin" finds "İlkin", "isiqli" "Işıqlı". */
    static String fold(String value) {
        return Normalizer.normalize(value.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('ı', 'i').replace('ə', 'e');
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** {@code sort} is "field_asc" or "field_desc"; anything else means the default. */
    private static <T> Comparator<T> order(String sort, Map<String, Comparator<T>> byField, String defaultSort) {
        String wanted = sort != null && sort.matches("\\w+_(asc|desc)")
                && byField.containsKey(sort.substring(0, sort.lastIndexOf('_'))) ? sort : defaultSort;
        Comparator<T> order = byField.get(wanted.substring(0, wanted.lastIndexOf('_')));
        return wanted.endsWith("_desc") ? order.reversed() : order;
    }
}
