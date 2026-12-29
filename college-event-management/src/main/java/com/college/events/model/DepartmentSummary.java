package com.college.events.model;

/** A department with the number of students in it (admin dashboard cards). */
public record DepartmentSummary(Integer id, String code, String name, Integer studentCount) {
}
