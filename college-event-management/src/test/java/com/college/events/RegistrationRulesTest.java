package com.college.events;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.college.events.exception.ApiException;
import com.college.events.model.Event;
import com.college.events.repository.RegistrationRepository;
import com.college.events.service.RegistrationService;

/** Tests for the rules "who may register for which event". No database is needed. */
class RegistrationRulesTest {

    // a fake repository: pretends the student has already registered when "alreadyRegistered" is true
    private RegistrationService serviceWith(boolean alreadyRegistered) {
        RegistrationRepository fakeRepo = new RegistrationRepository(null) {
            @Override
            public boolean exists(int userId, int eventId) {
                return alreadyRegistered;
            }
        };
        return new RegistrationService(fakeRepo, null);
    }

    private Event event(String status, LocalDate date, LocalDate deadline, int max, int registered, String fee) {
        return new Event(1, "Test Event", "desc", "Technical", date, "10:00 AM", "Hall", "Club",
                max, new BigDecimal(fee), deadline, status, registered);
    }

    @Test
    void openEventAllowsRegistration() {
        Event e = event("APPROVED", LocalDate.now().plusDays(5), LocalDate.now().plusDays(3), 10, 2, "0");
        assertDoesNotThrow(() -> serviceWith(false).ensureEligible(7, e));
    }

    @Test
    void pendingEventIsRejected() {
        Event e = event("PENDING", LocalDate.now().plusDays(5), null, 10, 0, "0");
        assertThrows(ApiException.class, () -> serviceWith(false).ensureEligible(7, e));
    }

    @Test
    void cancelledEventIsRejected() {
        Event e = event("CANCELLED", LocalDate.now().plusDays(5), null, 10, 0, "0");
        assertThrows(ApiException.class, () -> serviceWith(false).ensureEligible(7, e));
    }

    @Test
    void pastEventIsRejected() {
        Event e = event("APPROVED", LocalDate.now().minusDays(1), null, 10, 0, "0");
        assertThrows(ApiException.class, () -> serviceWith(false).ensureEligible(7, e));
    }

    @Test
    void passedDeadlineIsRejected() {
        Event e = event("APPROVED", LocalDate.now().plusDays(5), LocalDate.now().minusDays(1), 10, 0, "0");
        assertThrows(ApiException.class, () -> serviceWith(false).ensureEligible(7, e));
    }

    @Test
    void deadlineTodayIsStillAllowed() {
        Event e = event("APPROVED", LocalDate.now().plusDays(5), LocalDate.now(), 10, 0, "0");
        assertDoesNotThrow(() -> serviceWith(false).ensureEligible(7, e));
    }

    @Test
    void fullEventIsRejected() {
        Event e = event("APPROVED", LocalDate.now().plusDays(5), null, 10, 10, "0");
        assertThrows(ApiException.class, () -> serviceWith(false).ensureEligible(7, e));
    }

    @Test
    void duplicateRegistrationIsRejected() {
        Event e = event("APPROVED", LocalDate.now().plusDays(5), null, 10, 1, "0");
        assertThrows(ApiException.class, () -> serviceWith(true).ensureEligible(7, e));
    }

    @Test
    void paidAndFreeEventsAreRecognised() {
        RegistrationService service = serviceWith(false);
        assertTrue(service.isPaid(event("APPROVED", LocalDate.now().plusDays(5), null, 10, 0, "100.00")));
        assertFalse(service.isPaid(event("APPROVED", LocalDate.now().plusDays(5), null, 10, 0, "0.00")));
        assertEquals(false, service.isPaid(event("APPROVED", LocalDate.now().plusDays(5), null, 10, 0, "0")));
    }
}
