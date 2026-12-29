package com.college.events.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.college.events.model.Notification;

/**
 * SQL queries for the "notifications" table.
 *
 * Every insert uses "INSERT IGNORE". The table has UNIQUE (user_id, dedupe_key), so if the
 * same notification (same dedupe_key) is inserted again for the same student, MySQL simply
 * skips it. That is how we AVOID DUPLICATE NOTIFICATIONS.
 */
@Repository
public class NotificationRepository {

    private static final String INSERT_COLUMNS =
            "INSERT IGNORE INTO notifications (user_id, event_id, type, title, message, dedupe_key) ";

    private final JdbcTemplate jdbc;
    private final RowMapper<Notification> mapper = new DataClassRowMapper<>(Notification.class);

    public NotificationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ creating notifications
    // Returns how many rows were really inserted (0 = it already existed)

    public int insertForUser(int userId, Integer eventId, String type, String title,
                             String message, String dedupeKey) {
        return jdbc.update(INSERT_COLUMNS + "VALUES (?, ?, ?, ?, ?, ?)",
                userId, eventId, type, title, message, dedupeKey);
    }

    // Every student in the system
    public int insertForAllStudents(int eventId, String type, String title, String message, String dedupeKey) {
        return jdbc.update(INSERT_COLUMNS
                        + "SELECT u.id, ?, ?, ?, ?, ? FROM users u WHERE u.role = 'STUDENT'",
                eventId, type, title, message, dedupeKey);
    }

    // Only the students registered for this event
    public int insertForEventParticipants(int eventId, String type, String title,
                                          String message, String dedupeKey) {
        return jdbc.update(INSERT_COLUMNS
                        + "SELECT r.user_id, ?, ?, ?, ?, ? FROM registrations r WHERE r.event_id = ?",
                eventId, type, title, message, dedupeKey, eventId);
    }

    // Reminder for registered students: event is "daysAhead" days away (1 = tomorrow, 0 = today)
    public int insertEventReminders(int daysAhead, String whenText, String keyPrefix) {
        return jdbc.update(INSERT_COLUMNS
                        + "SELECT r.user_id, e.id, 'REMINDER', CONCAT('Reminder: ', e.title, ' is ', ?), "
                        + "CONCAT(e.title, ' is ', ?, ' at ', e.venue, ' (', COALESCE(e.event_time, 'time to be announced'), "
                        + "'). Don''t forget to attend!'), "
                        + "CONCAT(?, e.id) "
                        + "FROM registrations r JOIN events e ON r.event_id = e.id "
                        + "WHERE e.status = 'APPROVED' AND e.event_date = DATE_ADD(CURDATE(), INTERVAL ? DAY)",
                whenText, whenText, keyPrefix, daysAhead);
    }

    // Reminder for students who have NOT registered yet: registration closes today or tomorrow
    public int insertDeadlineReminders() {
        return jdbc.update(INSERT_COLUMNS
                + "SELECT u.id, e.id, 'DEADLINE', CONCAT('Registration closing soon: ', e.title), "
                + "CONCAT('Last date to register for ', e.title, ' is ', DATE_FORMAT(e.registration_deadline, '%d %b %Y'), "
                + "'. Register now!'), "
                + "CONCAT('DEADLINE:', e.id) "
                + "FROM users u CROSS JOIN events e "
                + "WHERE u.role = 'STUDENT' AND e.status = 'APPROVED' "
                + "AND e.registration_deadline BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 1 DAY) "
                + "AND e.event_date >= CURDATE() "
                + "AND NOT EXISTS (SELECT 1 FROM registrations r WHERE r.user_id = u.id AND r.event_id = e.id) "
                + "AND (SELECT COUNT(*) FROM registrations r2 WHERE r2.event_id = e.id) < e.max_participants");
    }

    // ------------------------------------------------------------------ reading
    public List<Notification> findByUser(int userId, int limit) {
        return jdbc.query("SELECT id, event_id, type, title, message, is_read AS seen, "
                        + "DATE_FORMAT(created_at, '%d %b %Y, %h:%i %p') AS created_at "
                        + "FROM notifications WHERE user_id = ? ORDER BY id DESC LIMIT ?",
                mapper, userId, limit);
    }

    public Optional<Notification> findLatestUnread(int userId) {
        List<Notification> list = jdbc.query("SELECT id, event_id, type, title, message, is_read AS seen, "
                        + "DATE_FORMAT(created_at, '%d %b %Y, %h:%i %p') AS created_at "
                        + "FROM notifications WHERE user_id = ? AND is_read = FALSE ORDER BY id DESC LIMIT 1",
                mapper, userId);
        return list.stream().findFirst();
    }

    public int countUnread(int userId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = FALSE", Integer.class, userId);
        return count == null ? 0 : count;
    }

    // ------------------------------------------------------------------ marking as read
    // "AND user_id = ?" makes sure a student can only change HIS OWN notifications
    public int markRead(int notificationId, int userId) {
        return jdbc.update("UPDATE notifications SET is_read = TRUE WHERE id = ? AND user_id = ?",
                notificationId, userId);
    }

    public int markAllRead(int userId) {
        return jdbc.update("UPDATE notifications SET is_read = TRUE WHERE user_id = ? AND is_read = FALSE", userId);
    }
}
