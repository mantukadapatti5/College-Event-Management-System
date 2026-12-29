package com.college.events.model;

/** JSON sent from the login form. */
public record LoginRequest(String email, String password) {
}
