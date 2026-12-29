package com.college.events.repository;

import java.sql.Date;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.college.events.model.Event;

/** All SQL queries related to the "events" table. */
@Repository
public class EventRepository {

    // Every query selects the event columns + how many students have registered
    private static final String SELECT_EVENT =
            "SELECT e.*, (SELECT COUNT(*) FROM registrations r WHERE r.event_id = e.id) AS registered_count "
            + "FROM events e ";

    private final JdbcTemplate jdbc;
    private final RowMapper<Event> eventMapper = new DataClassRowMapper<>(Event.class);

    public EventRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Events students can see: APPROVED ones and CANCELLED ones (so they know it was cancelled)
    public List<Event> findPublic() {
        return jdbc.query(SELECT_EVENT + "WHERE e.status IN ('APPROVED', 'CANCELLED') ORDER BY e.event_date ASC",
                eventMapper);
    }

    // All events (what admin sees)
    public List<Event> findAll() {
        return jdbc.query(SELECT_EVENT + "ORDER BY e.event_date DESC", eventMapper);
    }

    public Optional<Event> findById(int id) {
        List<Event> list = jdbc.query(SELECT_EVENT + "WHERE e.id = ?", eventMapper, id);
        return list.stream().findFirst();
    }

    // New events always start as PENDING until the admin approves them
    public void create(Event e) {
        jdbc.update("INSERT INTO events (title, description, category, event_date, event_time, venue, organizer, "
                        + "max_participants, registration_fee, registration_deadline, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING')",
                e.title(), e.description(), e.category(), Date.valueOf(e.eventDate()), e.eventTime(),
                e.venue(), e.organizer(), e.maxParticipants(), e.registrationFee(),
                e.registrationDeadline() == null ? null : Date.valueOf(e.registrationDeadline()));
    }

    public void update(int id, Event e) {
        jdbc.update("UPDATE events SET title = ?, description = ?, category = ?, event_date = ?, event_time = ?, "
                        + "venue = ?, organizer = ?, max_participants = ?, registration_fee = ?, "
                        + "registration_deadline = ? WHERE id = ?",
                e.title(), e.description(), e.category(), Date.valueOf(e.eventDate()), e.eventTime(),
                e.venue(), e.organizer(), e.maxParticipants(), e.registrationFee(),
                e.registrationDeadline() == null ? null : Date.valueOf(e.registrationDeadline()), id);
    }

    public void updateStatus(int id, String status) {
        jdbc.update("UPDATE events SET status = ? WHERE id = ?", status, id);
    }

    // Registrations of this event are deleted automatically (ON DELETE CASCADE)
    public void delete(int id) {
        jdbc.update("DELETE FROM events WHERE id = ?", id);
    }

    public int countAll() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM events", Integer.class);
        return count == null ? 0 : count;
    }

    public int countByStatus(String status) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM events WHERE status = ?", Integer.class, status);
        return count == null ? 0 : count;
    }
}
