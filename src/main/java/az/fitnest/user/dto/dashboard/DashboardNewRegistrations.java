package az.fitnest.user.dto.dashboard;

import java.time.LocalDate;

/** Both days inclusive. */
public record DashboardNewRegistrations(long count, LocalDate from, LocalDate to) {}
