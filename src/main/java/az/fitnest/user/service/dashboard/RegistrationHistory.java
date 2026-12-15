package az.fitnest.user.service.dashboard;

import az.fitnest.identity.grpc.CustomerGrowthResponse;
import az.fitnest.identity.grpc.GrowthPoint;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** New customers per Baku day. */
record RegistrationHistory(Map<LocalDate, Long> byDay) {

    static RegistrationHistory of(CustomerGrowthResponse growth) {
        return new RegistrationHistory(growth.getDataPointsList().stream().collect(
                Collectors.toMap(point -> LocalDate.parse(point.getPeriodLabel()), GrowthPoint::getNewCustomers)));
    }

    /** One value per day, zero for days without registrations. */
    List<Double> between(LocalDate from, LocalDate to) {
        return from.datesUntil(to.plusDays(1)).map(day -> (double) byDay.getOrDefault(day, 0L)).toList();
    }

    long count(LocalDate from, LocalDate to) {
        return from.datesUntil(to.plusDays(1)).mapToLong(day -> byDay.getOrDefault(day, 0L)).sum();
    }

    /** Customers at the end of each day, counted back from the total at the end of the last one. */
    List<Double> totals(LocalDate from, LocalDate to, long totalAtEnd) {
        List<Double> totals = new ArrayList<>();
        long total = totalAtEnd;
        for (LocalDate day = to; !day.isBefore(from); day = day.minusDays(1)) {
            totals.add((double) total);
            total -= byDay.getOrDefault(day, 0L);
        }
        Collections.reverse(totals);
        return totals;
    }
}
