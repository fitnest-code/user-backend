package az.fitnest.user.controller;

import az.fitnest.user.exception.BadRequestException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** Every day of a range becomes a value in the response, so its length is limited. */
record DashboardRange(LocalDate from, LocalDate to) {

    private static final int MAX_DAYS = 366;

    DashboardRange {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days < 1 || days > MAX_DAYS) {
            throw new BadRequestException(
                    "dateFrom must not be after dateTo, and the range is at most " + MAX_DAYS + " days");
        }
    }

    /** The last 30 days unless stated otherwise. */
    static DashboardRange of(LocalDate dateFrom, LocalDate dateTo) {
        LocalDate to = dateTo != null ? dateTo : LocalDate.now(ZoneId.of("Asia/Baku"));
        return new DashboardRange(dateFrom != null ? dateFrom : to.minusDays(29), to);
    }
}
