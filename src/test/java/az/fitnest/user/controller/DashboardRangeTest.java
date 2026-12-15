package az.fitnest.user.controller;

import az.fitnest.user.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DashboardRangeTest {

    private static final LocalDate TO = LocalDate.of(2026, 12, 15);

    @Test
    void defaultsToThirtyDaysAndLimitsTheLength() {
        assertEquals(LocalDate.of(2026, 11, 16), DashboardRange.of(null, TO).from());
        assertThrows(BadRequestException.class, () -> DashboardRange.of(TO.plusDays(1), TO));
        assertThrows(BadRequestException.class, () -> DashboardRange.of(TO.minusDays(366), TO));
    }
}
