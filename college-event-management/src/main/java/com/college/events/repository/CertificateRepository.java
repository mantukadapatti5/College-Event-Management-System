package com.college.events.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.college.events.model.CertificateInfo;

/** SQL queries for the "certificates" table. */
@Repository
public class CertificateRepository {

    private final JdbcTemplate jdbc;
    private final RowMapper<CertificateInfo> mapper = new DataClassRowMapper<>(CertificateInfo.class);

    public CertificateRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Creates the certificate record the first time it is needed. Calling it again does nothing.
    public void ensureCertificate(int registrationId, String certificateNo) {
        jdbc.update("INSERT INTO certificates (registration_id, certificate_no) VALUES (?, ?) "
                        + "ON DUPLICATE KEY UPDATE registration_id = registration_id",
                registrationId, certificateNo);
    }

    // The student's department name is fetched from his registered profile (students -> departments)
    public Optional<CertificateInfo> findInfo(int registrationId) {
        String sql = "SELECT c.certificate_no, u.name AS student_name, s.usn, d.name AS department, s.semester, "
                + "e.title AS event_title, e.event_date, e.venue, e.organizer, "
                + "DATE_FORMAT(c.issued_at, '%d %M %Y') AS issued_on "
                + "FROM certificates c "
                + "JOIN registrations r ON c.registration_id = r.id "
                + "JOIN users u ON r.user_id = u.id "
                + "JOIN students s ON s.user_id = u.id "
                + "JOIN departments d ON s.department_id = d.id "
                + "JOIN events e ON r.event_id = e.id "
                + "WHERE c.registration_id = ?";
        List<CertificateInfo> list = jdbc.query(sql, mapper, registrationId);
        return list.stream().findFirst();
    }
}
