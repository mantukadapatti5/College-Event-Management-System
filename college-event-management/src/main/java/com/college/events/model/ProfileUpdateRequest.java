package com.college.events.model;

/** JSON sent when a student edits his own profile. */
public record ProfileUpdateRequest(String name, String phone, Integer semester, Integer departmentId) {
}
