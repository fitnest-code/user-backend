package az.fitnest.user.controller;

import az.fitnest.user.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AdminCustomersControllerTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 15);

    @Test
    void searchAndDatesAreValidated() {
        assertDoesNotThrow(() -> AdminCustomersController.validate("a".repeat(100), D, D));
        assertDoesNotThrow(() -> AdminCustomersController.validate(null, null, null));
        assertThrows(BadRequestException.class, () -> AdminCustomersController.validate("a".repeat(101), null, null));
        assertThrows(BadRequestException.class, () -> AdminCustomersController.validate(null, D, null));
        assertThrows(BadRequestException.class, () -> AdminCustomersController.validate(null, null, D));
        assertThrows(BadRequestException.class, () -> AdminCustomersController.validate(null, D.plusDays(1), D));
    }
}
