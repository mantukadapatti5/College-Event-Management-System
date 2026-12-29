package com.college.events.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs by itself in the background (no one has to click anything).
 * Every hour it creates reminders:
 *   - "event is tomorrow" and "event is today" for registered students
 *   - "registration closes soon" for students who have not registered yet
 * Duplicates are blocked by the database, so running it many times is safe.
 */
@Component
public class ReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);

    private final NotificationService notificationService;

    public ReminderScheduler(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    // first run 30 seconds after start-up, then once every hour
    @Scheduled(initialDelay = 30000, fixedDelay = 3600000)
    public void sendReminders() {
        try {
            int created = notificationService.sendDueReminders();
            log.info("Reminder job finished. New notifications created: {}", created);
        } catch (RuntimeException e) {
            log.warn("Reminder job failed: {}", e.getMessage());
        }
    }
}
