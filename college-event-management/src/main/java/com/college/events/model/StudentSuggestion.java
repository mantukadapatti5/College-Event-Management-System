package com.college.events.model;

/** One search suggestion shown while the admin types in the student search box. */
public record StudentSuggestion(Integer id, String name, String usn,
                                String departmentCode, Integer semester) {
}
