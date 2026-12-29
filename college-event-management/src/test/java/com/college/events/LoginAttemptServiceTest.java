package com.college.events;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.college.events.exception.ApiException;
import com.college.events.service.LoginAttemptService;

/** Tests for the brute-force protection. */
class LoginAttemptServiceTest {

    @Test
    void accountIsLockedAfterTooManyWrongPasswords() {
        LoginAttemptService service = new LoginAttemptService(3, 15);

        service.recordFailure("a@atme.com");
        service.recordFailure("a@atme.com");
        assertDoesNotThrow(() -> service.checkAllowed("a@atme.com"));   // 2 failures: still allowed

        service.recordFailure("a@atme.com");                             // 3rd failure -> locked
        assertThrows(ApiException.class, () -> service.checkAllowed("a@atme.com"));
    }

    @Test
    void correctLoginResetsTheCounter() {
        LoginAttemptService service = new LoginAttemptService(3, 15);

        service.recordFailure("b@atme.com");
        service.recordFailure("b@atme.com");
        service.recordSuccess("b@atme.com");
        service.recordFailure("b@atme.com");
        service.recordFailure("b@atme.com");

        assertDoesNotThrow(() -> service.checkAllowed("b@atme.com"));   // only 2 failures since reset
    }

    @Test
    void otherAccountsAreNotAffected() {
        LoginAttemptService service = new LoginAttemptService(2, 15);

        service.recordFailure("c@atme.com");
        service.recordFailure("c@atme.com");

        assertThrows(ApiException.class, () -> service.checkAllowed("c@atme.com"));
        assertDoesNotThrow(() -> service.checkAllowed("d@atme.com"));
    }
}
