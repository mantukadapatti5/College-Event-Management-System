package com.college.events.repository;

import java.util.List;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.college.events.model.Department;

/** SQL queries for the "departments" table. */
@Repository
public class DepartmentRepository {

    private final JdbcTemplate jdbc;
    private final RowMapper<Department> mapper = new DataClassRowMapper<>(Department.class);

    public DepartmentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Department> findAll() {
        return jdbc.query("SELECT id, code, name FROM departments ORDER BY name", mapper);
    }

    public boolean exists(int id) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM departments WHERE id = ?", Integer.class, id);
        return count != null && count > 0;
    }
}
