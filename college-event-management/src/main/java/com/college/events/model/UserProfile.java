package com.college.events.model;

/**
 * Full profile of a user (safe to send to the browser - no password).
 * For the admin, usn / semester / department fields are null.
 */
public record UserProfile(Integer id, String name, String email, String role,
                          String usn, String phone, Integer semester,
                          Integer departmentId, String departmentCode, String department) {
}
