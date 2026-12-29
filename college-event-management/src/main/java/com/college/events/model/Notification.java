package com.college.events.model;

/** One notification shown to a student. "seen" is true once the student marked it as read. */
public record Notification(Integer id, Integer eventId, String type, String title,
                           String message, Boolean seen, String createdAt) {
}
