package az.fitnest.user.controller;

import az.fitnest.user.exception.BadRequestException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** Every day of a range becomes a value in the response, so its length is limited. */
record DashboardRange(LocalDate from, LocalDate to) {

    private static final int MAX_DAYS = 366;

    /** All of them end today, except the two that name another end. */
    enum Preset {
        TODAY, YESTERDAY, LAST_7_DAYS, LAST_30_DAYS, THIS_MONTH, LAST_MONTH, LAST_3_MONTHS, THIS_YEAR, CUSTOM
    }

    DashboardRange {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days < 1 || days > MAX_DAYS) {
            throw new BadRequestException(
                    "dateFrom must not be after dateTo, and the range is at most " + MAX_DAYS + " days");
        }
    }

    /** The last 30 days unless stated otherwise. */
    static DashboardRange of(LocalDate dateFrom, LocalDate dateTo) {
        LocalDate to = dateTo != null ? dateTo : today();
        return new DashboardRange(dateFrom != null ? dateFrom : to.minusDays(29), to);
    }

    static DashboardRange of(Preset preset, LocalDate dateFrom, LocalDate dateTo) {
        LocalDate today = today();
        return switch (preset) {
            case TODAY -> new DashboardRange(today, today);
            case YESTERDAY -> new DashboardRange(today.minusDays(1), today.minusDays(1));
            case LAST_7_DAYS -> new DashboardRange(today.minusDays(6), today);
            case LAST_30_DAYS -> new DashboardRange(today.minusDays(29), today);
            case THIS_MONTH -> new DashboardRange(today.withDayOfMonth(1), today);
            case LAST_MONTH -> {
                LocalDate firstOfThis = today.withDayOfMonth(1);
                yield new DashboardRange(firstOfThis.minusMonths(1), firstOfThis.minusDays(1));
            }
            case LAST_3_MONTHS -> new DashboardRange(today.minusDays(89), today);
            case THIS_YEAR -> new DashboardRange(today.withDayOfYear(1), today);
            case CUSTOM -> {
                if (dateFrom == null || dateTo == null) {
                    throw new BadRequestException("dateFrom and dateTo are required for CUSTOM");
                }
                yield new DashboardRange(dateFrom, dateTo);
            }
        };
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Baku"));
    }
}
