package com.college.events.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.college.events.model.Department;
import com.college.events.repository.DepartmentRepository;

/** The list of departments (used by the sign-up form, profile and admin filters). */
@RestController
@RequestMapping("/api/departments")
public class DepartmentController {

    private final DepartmentRepository departmentRepo;

    public DepartmentController(DepartmentRepository departmentRepo) {
        this.departmentRepo = departmentRepo;
    }

    // GET /api/departments  (no login needed - the sign-up page needs it)
    @GetMapping
    public List<Department> all() {
        return departmentRepo.findAll();
    }
}
