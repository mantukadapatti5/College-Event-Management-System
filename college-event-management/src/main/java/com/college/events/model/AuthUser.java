package com.college.events.model;

/** The logged-in person, read from the JWT token (no password, no database call needed). */
public record AuthUser(Integer id, String name, String role) {
}
