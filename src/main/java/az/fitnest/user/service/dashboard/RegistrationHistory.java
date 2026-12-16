package az.fitnest.user.service.dashboard;

import az.fitnest.identity.grpc.Registration;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** New customers per Baku day. */
record RegistrationHistory(Map<LocalDate, List<Long>> byDay) {

    static RegistrationHistory of(List<Registration> registrations, Set<Long> customerIds) {
        return new RegistrationHistory(registrations.stream()
                .filter(registration -> customerIds.contains(registration.getUserId()))
                .collect(Collectors.groupingBy(registration -> LocalDate.parse(registration.getDay()),
                        Collectors.mapping(Registration::getUserId, Collectors.toList()))));
    }

    /** Goes over the recorded days, so the cost does not depend on how far apart the dates are. */
    Set<Long> userIds(LocalDate from, LocalDate to) {
        return byDay.entrySet().stream()
                .filter(entry -> !entry.getKey().isBefore(from) && !entry.getKey().isAfter(to))
                .flatMap(entry -> entry.getValue().stream())
                .collect(Collectors.toSet());
    }

    long count(LocalDate from, LocalDate to) {
        return userIds(from, to).size();
    }

    /** Customers at the end of each day, counted back from the total at the end of the last one. */
    List<Double> totals(LocalDate from, LocalDate to, long totalAtEnd) {
        List<Double> totals = new ArrayList<>();
        long total = totalAtEnd;
        for (LocalDate day = to; !day.isBefore(from); day = day.minusDays(1)) {
            totals.add((double) total);
            total -= byDay.getOrDefault(day, List.of()).size();
        }
        Collections.reverse(totals);
        return totals;
    }
}
