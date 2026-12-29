package com.college.events.config;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.college.events.model.AuthUser;
import com.college.events.service.JwtService;
import com.college.events.util.AuthUtil;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The "security guard" at the door. EVERY request passes through this filter first.
 *
 *  1. Adds safe HTTP headers.
 *  2. Reads the JWT token (cookie or Authorization header) and finds out who the user is.
 *  3. Blocks forged requests from other websites (CSRF): every POST / PUT / DELETE to /api
 *     must carry the header  X-Requested-With: XMLHttpRequest  (our JavaScript adds it).
 *  4. Protects PRIVATE PAGES and PRIVATE APIs:
 *        admin pages / APIs      -> only ADMIN
 *        dashboard, registrations, notifications, payments, profile -> any logged-in user
 *     Pages redirect to the login page; APIs answer 401 / 403.
 *
 * The controllers check the role again (defence in depth).
 */
@Component
public class AuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    public AuthFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {

        String path = currentPath(request);
        boolean isApi = path.startsWith("/api/");

        // ---- 1. safe headers ----
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "same-origin");
        if (isApi) {
            response.setHeader("Cache-Control", "no-store");
        }

        // ---- 2. who is calling? ----
        AuthUser user = jwtService.parse(AuthUtil.extractToken(request));
        if (user != null) {
            request.setAttribute(AuthUtil.REQUEST_ATTRIBUTE, user);
        }

        // ---- 3. CSRF protection ----
        if (isApi && isStateChanging(request.getMethod()) && !path.equals("/api/payments/webhook")
                && !"XMLHttpRequest".equals(request.getHeader("X-Requested-With"))) {
            writeJson(response, HttpServletResponse.SC_FORBIDDEN, "Invalid request");
            return;
        }

        // ---- 4. private pages and APIs ----
        String needed = requiredAccess(path);
        if (needed != null) {
            if (user == null) {
                deny(request, response, isApi, HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
            if ("ADMIN".equals(needed) && !"ADMIN".equals(user.role())) {
                deny(request, response, isApi, HttpServletResponse.SC_FORBIDDEN);
                return;
            }
        }

        chain.doFilter(request, response);
    }

    // null = public,  "LOGIN" = any logged-in user,  "ADMIN" = admin only
    private String requiredAccess(String path) {
        if (matches(path, "/admin.html") || matches(path, "/api/admin")) {
            return "ADMIN";
        }
        if (path.equals("/api/payments/webhook")) {
            return null;   // called by Razorpay; protected by its own signature check
        }
        if (matches(path, "/dashboard.html") || matches(path, "/my-registrations.html")
                || matches(path, "/certificate.html") || matches(path, "/api/registrations")
                || matches(path, "/api/notifications") || matches(path, "/api/profile")
                || matches(path, "/api/payments")) {
            return "LOGIN";
        }
        return null;
    }

    private boolean matches(String path, String base) {
        return path.equals(base) || path.startsWith(base + "/");
    }

    private boolean isStateChanging(String method) {
        return "POST".equals(method) || "PUT".equals(method) || "DELETE".equals(method) || "PATCH".equals(method);
    }

    // The servlet path is already decoded and cleaned by Tomcat (no "..", no ";jsessionid").
    // Lower-case so "/Admin.HTML" cannot sneak past the check on Windows.
    private String currentPath(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || path.isEmpty()) {
            path = request.getRequestURI();
        }
        return path.toLowerCase(Locale.ROOT);
    }

    private void deny(HttpServletRequest request, HttpServletResponse response,
                      boolean isApi, int status) throws IOException {
        if (isApi) {
            writeJson(response, status,
                    status == HttpServletResponse.SC_UNAUTHORIZED ? "Please login first" : "You are not allowed to do this");
        } else if (status == HttpServletResponse.SC_UNAUTHORIZED) {
            // not logged in -> go to login, then come back to this page
            String back = request.getServletPath()
                    + (request.getQueryString() != null ? "?" + request.getQueryString() : "");
            response.sendRedirect("/login.html?next=" + URLEncoder.encode(back, StandardCharsets.UTF_8));
        } else {
            response.sendRedirect("/index.html");   // logged in but wrong role
        }
    }

    private void writeJson(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
