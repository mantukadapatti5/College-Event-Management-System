package com.college.events.model;

/** Used only while logging in: the row from "users" including the password hash. */
public record LoginUser(Integer id, String name, String email, String password, String role) {
}
