package com.college.events.model;

/** JSON sent from the sign-up form. */
public record RegisterRequest(String name, String usn, String email, String password,
                              Integer departmentId, Integer semester, String phone) {
}
