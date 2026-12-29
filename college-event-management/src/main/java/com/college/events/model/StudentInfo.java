package com.college.events.model;

/** One line of the admin's student list. */
public record StudentInfo(Integer id, String name, String usn, String email,
                          String departmentCode, String department, Integer semester,
                          String phone, Integer totalRegistrations) {
}
