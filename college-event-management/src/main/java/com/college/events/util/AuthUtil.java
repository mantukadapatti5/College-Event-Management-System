package com.college.events.util;

import org.springframework.http.HttpStatus;

import com.college.events.exception.ApiException;
import com.college.events.model.AuthUser;
import com.college.events.service.JwtService;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Login / role checks (our "Role-Based Access Control").
 * The AuthFilter reads the JWT token of every request and puts the user in the request.
 * Controllers then call requireLogin / requireAdmin / requireStudent at the top of a method.
 */
public class AuthUtil {

    public static final String REQUEST_ATTRIBUTE = "authUser";

    // Finds the JWT in the request: first "Authorization: Bearer <token>", otherwise the login cookie
    public static String extractToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (JwtService.COOKIE_NAME.equals(cookie.getName())) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }

    // Returns the logged-in user, or null if nobody is logged in
    public static AuthUser getUser(HttpServletRequest request) {
        return (AuthUser) request.getAttribute(REQUEST_ATTRIBUTE);
    }

    // Stops the request with "401 Unauthorized" if the user is not logged in
    public static AuthUser requireLogin(HttpServletRequest request) {
        AuthUser user = getUser(request);
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Please login first");
        }
        return user;
    }

    // Stops the request with "403 Forbidden" if the user is not an admin
    public static AuthUser requireAdmin(HttpServletRequest request) {
        AuthUser user = requireLogin(request);
        if (!"ADMIN".equals(user.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only admin can do this");
        }
        return user;
    }

    // Stops the request with "403 Forbidden" if the user is not a student
    public static AuthUser requireStudent(HttpServletRequest request) {
        AuthUser user = requireLogin(request);
        if (!"STUDENT".equals(user.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only students can do this");
        }
        return user;
    }
}
