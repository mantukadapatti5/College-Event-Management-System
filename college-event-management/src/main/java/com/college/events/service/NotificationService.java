package com.college.events.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.springframework.stereotype.Service;

import com.college.events.model.Event;
import com.college.events.repository.NotificationRepository;

/**
 * Decides WHEN a notification is created and WHAT it says.
 * Every notification has a "dedupe key" so the same notification is never stored twice.
 */
@Service
public class NotificationService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MINUTE_KEY = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    private final NotificationRepository repo;
    private final NotificationStreamService stream;

    public NotificationService(NotificationRepository repo, NotificationStreamService stream) {
        this.repo = repo;
        this.stream = stream;
    }

    // ------------------------------------------------------------------ admin published an event
    /** Every student gets "new event" (only once per event, even if admin approves it again). */
    public void eventPublished(Event e) {
        StringBuilder msg = new StringBuilder(e.title() + " is now open for registration. ");
        msg.append("Date: ").append(e.eventDate().format(DATE)).append(", Venue: ").append(e.venue()).append(". ");
        if (isPaid(e)) {
            msg.append("Fee: Rs. ").append(e.registrationFee().stripTrailingZeros().toPlainString()).append(". ");
        } else {
            msg.append("Free entry. ");
        }
        if (e.registrationDeadline() != null) {
            msg.append("Register by ").append(e.registrationDeadline().format(DATE)).append(".");
        }
        int rows = repo.insertForAllStudents(e.id(), "NEW_EVENT", cut("New event: " + e.title(), 150),
                cut(msg.toString().trim(), 500), "NEW_EVENT:" + e.id());
        if (rows > 0) {
            stream.pushToAllConnected();
        }
    }

    // ------------------------------------------------------------------ admin edited an event
    /** Registered students are told only if date, time, venue or title really changed. */
    public void eventUpdated(Event before, Event after) {
        if (!"APPROVED".equals(after.status())) {
            return;
        }
        List<String> changes = new ArrayList<>();
        if (!Objects.equals(before.title(), after.title())) {
            changes.add("Title changed to \"" + after.title() + "\"");
        }
        if (!Objects.equals(before.eventDate(), after.eventDate())) {
            changes.add("Date changed from " + before.eventDate().format(DATE) + " to " + after.eventDate().format(DATE));
        }
        if (!Objects.equals(before.eventTime(), after.eventTime())) {
            changes.add("Time changed to " + (after.eventTime() == null ? "to be announced" : after.eventTime()));
        }
        if (!Objects.equals(before.venue(), after.venue())) {
            changes.add("Venue changed from " + before.venue() + " to " + after.venue());
        }
        if (changes.isEmpty()) {
            return;
        }
        // minute-based key: a double click on "Save" does not create two notifications
        String key = "UPDATE:" + after.id() + ":" + LocalDateTime.now().format(MINUTE_KEY);
        int rows = repo.insertForEventParticipants(after.id(), "EVENT_UPDATED",
                cut("Event updated: " + after.title(), 150),
                cut(String.join(". ", changes) + ".", 500), key);
        if (rows > 0) {
            stream.pushToAllConnected();
        }
    }

    // ------------------------------------------------------------------ admin cancelled / deleted an event
    public void eventCancelled(Event e) {
        String msg = "We are sorry. " + e.title() + " scheduled on " + e.eventDate().format(DATE) + " has been cancelled."
                + (isPaid(e) ? " If you paid a fee, please contact the admin office about your refund." : "");
        int rows = repo.insertForEventParticipants(e.id(), "CANCELLED",
                cut("Event cancelled: " + e.title(), 150), cut(msg, 500), "CANCELLED:" + e.id());
        if (rows > 0) {
            stream.pushToAllConnected();
        }
    }

    // ------------------------------------------------------------------ registration confirmed
    public void registrationConfirmed(int userId, Event e, int registrationId, boolean paid) {
        String msg = "You are registered for " + e.title() + " on " + e.eventDate().format(DATE)
                + " at " + e.venue() + "." + (paid ? " Payment received and verified." : "");
        int rows = repo.insertForUser(userId, e.id(), "REGISTRATION",
                cut("Registration confirmed: " + e.title(), 150), cut(msg, 500), "REG_CONFIRMED:" + registrationId);
        if (rows > 0) {
            stream.pushToUser(userId);
        }
    }

    // ------------------------------------------------------------------ hourly reminders
    /** Called every hour by ReminderScheduler. Returns how many new notifications were created. */
    public int sendDueReminders() {
        int created = 0;
        created += repo.insertEventReminders(1, "tomorrow", "REMINDER_1D:");
        created += repo.insertEventReminders(0, "today", "REMINDER_TODAY:");
        created += repo.insertDeadlineReminders();
        if (created > 0) {
            stream.pushToAllConnected();
        }
        return created;
    }

    // ------------------------------------------------------------------ helpers
    private boolean isPaid(Event e) {
        return e.registrationFee() != null && e.registrationFee().compareTo(BigDecimal.ZERO) > 0;
    }

    private String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 3) + "...";
    }
}
