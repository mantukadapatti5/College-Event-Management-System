package com.college.events.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.college.events.model.Participant;
import com.college.events.model.Registration;
import com.college.events.model.RegistrationInfo;

/** All SQL queries related to the "registrations" table. */
@Repository
public class RegistrationRepository {

    private final JdbcTemplate jdbc;
    private final RowMapper<Registration> registrationMapper = new DataClassRowMapper<>(Registration.class);
    private final RowMapper<RegistrationInfo> infoMapper = new DataClassRowMapper<>(RegistrationInfo.class);
    private final RowMapper<Participant> participantMapper = new DataClassRowMapper<>(Participant.class);

    public RegistrationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean exists(int userId, int eventId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM registrations WHERE user_id = ? AND event_id = ?",
                Integer.class, userId, eventId);
        return count != null && count > 0;
    }

    // paymentId is null for free events
    public void create(int userId, int eventId, Integer paymentId) {
        jdbc.update("INSERT INTO registrations (user_id, event_id, payment_id) VALUES (?, ?, ?)",
                userId, eventId, paymentId);
    }

    public Optional<Registration> findById(int id) {
        List<Registration> list = jdbc.query(
                "SELECT id, user_id, event_id, attended, payment_id FROM registrations WHERE id = ?",
                registrationMapper, id);
        return list.stream().findFirst();
    }

    public Optional<Registration> findByUserAndEvent(int userId, int eventId) {
        List<Registration> list = jdbc.query(
                "SELECT id, user_id, event_id, attended, payment_id FROM registrations "
                        + "WHERE user_id = ? AND event_id = ?",
                registrationMapper, userId, eventId);
        return list.stream().findFirst();
    }

    public void delete(int id) {
        jdbc.update("DELETE FROM registrations WHERE id = ?", id);
    }

    // All registrations of one student (for "My Registrations")
    public List<RegistrationInfo> findByUser(int userId) {
        String sql = "SELECT r.id, r.event_id, e.title AS event_title, e.event_date, e.venue, "
                + "e.status AS event_status, DATE_FORMAT(r.registered_at, '%d %b %Y') AS registered_at, "
                + "r.attended, p.amount AS amount_paid, p.payment_id AS payment_ref "
                + "FROM registrations r "
                + "JOIN events e ON r.event_id = e.id "
                + "LEFT JOIN payments p ON r.payment_id = p.id "
                + "WHERE r.user_id = ? ORDER BY e.event_date DESC";
        return jdbc.query(sql, infoMapper, userId);
    }

    // All students registered for one event (for the admin's participants list)
    public List<Participant> findParticipants(int eventId) {
        String sql = "SELECT r.id AS registration_id, u.id AS user_id, u.name, s.usn, u.email, "
                + "d.code AS department, s.semester, "
                + "DATE_FORMAT(r.registered_at, '%d %b %Y') AS registered_at, r.attended, "
                + "p.amount AS amount_paid "
                + "FROM registrations r "
                + "JOIN users u ON r.user_id = u.id "
                + "JOIN students s ON s.user_id = u.id "
                + "JOIN departments d ON s.department_id = d.id "
                + "LEFT JOIN payments p ON r.payment_id = p.id "
                + "WHERE r.event_id = ? ORDER BY u.name";
        return jdbc.query(sql, participantMapper, eventId);
    }

    public void setAttended(int registrationId, boolean attended) {
        jdbc.update("UPDATE registrations SET attended = ? WHERE id = ?", attended, registrationId);
    }

    public int countAll() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM registrations", Integer.class);
        return count == null ? 0 : count;
    }

    public int countAttended() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM registrations WHERE attended = TRUE", Integer.class);
        return count == null ? 0 : count;
    }
}
