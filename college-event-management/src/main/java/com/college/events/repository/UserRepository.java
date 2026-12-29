package com.college.events.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.college.events.model.DepartmentSummary;
import com.college.events.model.LoginUser;
import com.college.events.model.StudentInfo;
import com.college.events.model.StudentSuggestion;
import com.college.events.model.UserProfile;

/** All SQL queries related to users and students (the "users", "students" and "departments" tables). */
@Repository
public class UserRepository {

    private final JdbcTemplate jdbc;
    private final RowMapper<LoginUser> loginMapper = new DataClassRowMapper<>(LoginUser.class);
    private final RowMapper<UserProfile> profileMapper = new DataClassRowMapper<>(UserProfile.class);
    private final RowMapper<StudentInfo> studentMapper = new DataClassRowMapper<>(StudentInfo.class);
    private final RowMapper<StudentSuggestion> suggestionMapper = new DataClassRowMapper<>(StudentSuggestion.class);
    private final RowMapper<DepartmentSummary> summaryMapper = new DataClassRowMapper<>(DepartmentSummary.class);

    public UserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ login / sign up
    public Optional<LoginUser> findLoginUserByEmail(String email) {
        List<LoginUser> list = jdbc.query(
                "SELECT id, name, email, password, role FROM users WHERE email = ?", loginMapper, email);
        return list.stream().findFirst();
    }

    public boolean existsByEmail(String email) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email);
        return count != null && count > 0;
    }

    public boolean existsByUsn(String usn) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE usn = ?", Integer.class, usn);
        return count != null && count > 0;
    }

    /**
     * Creates the login account (users table) AND the student profile (students table).
     * @Transactional = both inserts succeed together or none of them is saved.
     */
    @Transactional
    public void createStudent(String name, String email, String hashedPassword, String usn,
                              int departmentId, int semester, String phone) {
        jdbc.update("INSERT INTO users (name, email, password, role) VALUES (?, ?, ?, 'STUDENT')",
                name, email, hashedPassword);
        Integer userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Integer.class, email);
        jdbc.update("INSERT INTO students (user_id, usn, department_id, semester, phone) VALUES (?, ?, ?, ?, ?)",
                userId, usn, departmentId, semester, phone);
    }

    // ------------------------------------------------------------------ profile
    public Optional<UserProfile> findProfileById(int userId) {
        String sql = "SELECT u.id, u.name, u.email, u.role, s.usn, s.phone, s.semester, "
                + "d.id AS department_id, d.code AS department_code, d.name AS department "
                + "FROM users u "
                + "LEFT JOIN students s ON s.user_id = u.id "
                + "LEFT JOIN departments d ON s.department_id = d.id "
                + "WHERE u.id = ?";
        List<UserProfile> list = jdbc.query(sql, profileMapper, userId);
        return list.stream().findFirst();
    }

    @Transactional
    public void updateStudentProfile(int userId, String name, String phone, int semester, int departmentId) {
        jdbc.update("UPDATE users SET name = ? WHERE id = ?", name, userId);
        jdbc.update("UPDATE students SET phone = ?, semester = ?, department_id = ? WHERE user_id = ?",
                phone, semester, departmentId, userId);
    }

    // ------------------------------------------------------------------ admin: students
    /**
     * Student list with optional filters. Any filter that is null is ignored.
     * All values go in as "?" parameters (never joined into the SQL text),
     * so SQL injection is not possible.
     */
    public List<StudentInfo> searchStudents(String search, String departmentCode, Integer semester) {
        StringBuilder sql = new StringBuilder(
                "SELECT u.id, u.name, s.usn, u.email, d.code AS department_code, d.name AS department, "
                + "s.semester, s.phone, "
                + "(SELECT COUNT(*) FROM registrations r WHERE r.user_id = u.id) AS total_registrations "
                + "FROM users u "
                + "JOIN students s ON s.user_id = u.id "
                + "JOIN departments d ON s.department_id = d.id "
                + "WHERE 1 = 1 ");
        List<Object> params = new ArrayList<>();

        if (departmentCode != null) {
            sql.append("AND d.code = ? ");
            params.add(departmentCode);
        }
        if (semester != null) {
            sql.append("AND s.semester = ? ");
            params.add(semester);
        }
        if (search != null) {
            sql.append("AND (u.name LIKE ? OR s.usn LIKE ?) ");
            params.add("%" + search + "%");
            params.add("%" + search + "%");
        }
        sql.append("ORDER BY u.name LIMIT 300");

        return jdbc.query(sql.toString(), studentMapper, params.toArray());
    }

    // Short list for the "search suggestions" drop-down (max 8)
    public List<StudentSuggestion> suggestStudents(String search) {
        String sql = "SELECT u.id, u.name, s.usn, d.code AS department_code, s.semester "
                + "FROM users u "
                + "JOIN students s ON s.user_id = u.id "
                + "JOIN departments d ON s.department_id = d.id "
                + "WHERE u.name LIKE ? OR s.usn LIKE ? "
                + "ORDER BY u.name LIMIT 8";
        return jdbc.query(sql, suggestionMapper, "%" + search + "%", "%" + search + "%");
    }

    // Every department with its number of students (departments with 0 students are included)
    public List<DepartmentSummary> departmentSummary() {
        String sql = "SELECT d.id, d.code, d.name, COUNT(s.id) AS student_count "
                + "FROM departments d LEFT JOIN students s ON s.department_id = d.id "
                + "GROUP BY d.id, d.code, d.name "
                + "ORDER BY d.name";
        return jdbc.query(sql, summaryMapper);
    }

    public int countStudents() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM students", Integer.class);
        return count == null ? 0 : count;
    }

    @Transactional
    public boolean deleteStudent(int userId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users u JOIN students s ON s.user_id = u.id WHERE u.id = ?",
                Integer.class, userId);
        if (count == null || count == 0) {
            return false;
        }

        jdbc.update("DELETE FROM registrations WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM notifications WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM payments WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
        return true;
    }
}
