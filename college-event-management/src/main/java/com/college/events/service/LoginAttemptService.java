package com.college.events.service;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.college.events.exception.ApiException;

/**
 * Protects against password guessing (brute force).
 * After "maxAttempts" wrong passwords for the same email, that email is locked
 * for "lockMinutes" minutes. A correct login resets the counter.
 */
@Service
public class LoginAttemptService {

    private static class Attempt {
        int failures = 0;
        long lockedUntil = 0;
    }

    private final int maxAttempts;
    private final long lockMillis;
    private final Map<String, Attempt> attempts = new HashMap<>();

    public LoginAttemptService(@Value("${app.security.max-login-attempts:5}") int maxAttempts,
                               @Value("${app.security.lock-minutes:15}") long lockMinutes) {
        this.maxAttempts = maxAttempts;
        this.lockMillis = lockMinutes * 60 * 1000;
    }

    // Call BEFORE checking the password. Throws "429 Too Many Requests" if locked.
    public synchronized void checkAllowed(String key) {
        Attempt a = attempts.get(key);
        if (a != null && a.lockedUntil > System.currentTimeMillis()) {
            long minutesLeft = (a.lockedUntil - System.currentTimeMillis()) / 60000 + 1;
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed attempts. Try again after " + minutesLeft + " minute(s).");
        }
    }

    // Call after a WRONG password
    public synchronized void recordFailure(String key) {
        Attempt a = attempts.computeIfAbsent(key, k -> new Attempt());
        // an old lock has expired -> start counting again
        if (a.lockedUntil != 0 && a.lockedUntil <= System.currentTimeMillis()) {
            a.failures = 0;
            a.lockedUntil = 0;
        }
        a.failures++;
        if (a.failures >= maxAttempts) {
            a.lockedUntil = System.currentTimeMillis() + lockMillis;
        }
    }

    // Call after a CORRECT password
    public synchronized void recordSuccess(String key) {
        attempts.remove(key);
    }
}
