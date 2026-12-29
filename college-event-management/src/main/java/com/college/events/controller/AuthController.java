package com.college.events.controller;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.college.events.exception.ApiException;
import com.college.events.model.AuthUser;
import com.college.events.model.LoginRequest;
import com.college.events.model.LoginUser;
import com.college.events.model.RegisterRequest;
import com.college.events.model.UserProfile;
import com.college.events.repository.DepartmentRepository;
import com.college.events.repository.UserRepository;
import com.college.events.service.JwtService;
import com.college.events.service.LoginAttemptService;
import com.college.events.util.AuthUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Sign up, login, logout and "who am I". All URLs start with /api/auth */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Pattern NAME = Pattern.compile("^[A-Za-z][A-Za-z .'-]{1,99}$");
    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern USN = Pattern.compile("^[0-9][A-Za-z]{2}[0-9]{2}[A-Za-z]{2,3}[0-9]{3}$");
    private static final Pattern PHONE = Pattern.compile("^[6-9][0-9]{9}$");

    // A real BCrypt hash. Used to spend the same time when the email does not exist,
    // so attackers can not find out which emails are registered by measuring the response time.
    private static final String DUMMY_HASH = "$2a$10$GUpXkDPgl.t70yFOWQ.d9eKmK5/DRcrBpRbQCwxAlXbhALPC992f2";

    private final UserRepository userRepo;
    private final DepartmentRepository departmentRepo;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttempts;
    private final boolean cookieSecure;

    public AuthController(UserRepository userRepo, DepartmentRepository departmentRepo,
                          PasswordEncoder passwordEncoder, JwtService jwtService,
                          LoginAttemptService loginAttempts,
                          @Value("${app.jwt.cookie-secure:false}") boolean cookieSecure) {
        this.userRepo = userRepo;
        this.departmentRepo = departmentRepo;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginAttempts = loginAttempts;
        this.cookieSecure = cookieSecure;
    }

    // POST /api/auth/register  -> creates a new STUDENT account
    @PostMapping("/register")
    public Map<String, String> register(@RequestBody RegisterRequest req) {
        // ---------- validation ----------
        if (isBlank(req.name()) || isBlank(req.usn()) || isBlank(req.email()) || isBlank(req.password())
                || req.departmentId() == null || req.semester() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Name, USN, email, password, department and semester are required");
        }
        String name = req.name().trim();
        String email = req.email().trim().toLowerCase();
        String usn = req.usn().trim().toUpperCase();
        String phone = isBlank(req.phone()) ? null : req.phone().trim();

        if (!NAME.matcher(name).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Name can contain only letters, spaces, dot, hyphen and apostrophe");
        }
        if (email.length() > 100 || !EMAIL.matcher(email).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Please enter a valid email address");
        }
        if (!USN.matcher(usn).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Please enter a valid USN (example: 4AD24CS001)");
        }
        validatePassword(req.password());
        if (req.semester() < 1 || req.semester() > 8) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Semester must be between 1 and 8");
        }
        if (!departmentRepo.exists(req.departmentId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Please select a valid department");
        }
        if (phone != null && !PHONE.matcher(phone).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Phone number must be 10 digits");
        }
        if (userRepo.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "This email is already registered");
        }
        if (userRepo.existsByUsn(usn)) {
            throw new ApiException(HttpStatus.CONFLICT, "This USN is already registered");
        }

        // ---------- save (password is hashed with BCrypt, never stored as plain text) ----------
        userRepo.createStudent(name, email, passwordEncoder.encode(req.password()), usn,
                req.departmentId(), req.semester(), phone);

        return Map.of("message", "Account created successfully! Please login.");
    }

    // POST /api/auth/login  -> checks email + password, then sends the JWT in a secure cookie
    @PostMapping("/login")
    public UserProfile login(@RequestBody LoginRequest req, HttpServletResponse response) {
        if (isBlank(req.email()) || isBlank(req.password())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Please enter email and password");
        }
        String email = req.email().trim().toLowerCase();

        loginAttempts.checkAllowed(email);   // locked after too many wrong passwords

        Optional<LoginUser> found = userRepo.findLoginUserByEmail(email);
        boolean passwordOk = passwordEncoder.matches(req.password(), found.isPresent() ? found.get().password() : DUMMY_HASH);

        if (found.isEmpty() || !passwordOk) {
            loginAttempts.recordFailure(email);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        loginAttempts.recordSuccess(email);

        LoginUser user = found.get();
        String token = jwtService.createToken(new AuthUser(user.id(), user.name(), user.role()));
        addTokenCookie(response, token, Duration.ofSeconds(jwtService.expirySeconds()));

        return userRepo.findProfileById(user.id())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
    }

    // POST /api/auth/logout  -> the token is cancelled on the server and the cookie is removed
    @PostMapping("/logout")
    public Map<String, String> logout(HttpServletRequest request, HttpServletResponse response) {
        jwtService.revoke(AuthUtil.extractToken(request));
        addTokenCookie(response, "", Duration.ZERO);
        return Map.of("message", "Logged out");
    }

    // GET /api/auth/me  -> used by every page to know who is logged in
    @GetMapping("/me")
    public Map<String, Object> me(HttpServletRequest request) {
        AuthUser user = AuthUtil.getUser(request);
        Optional<UserProfile> profile = user == null ? Optional.empty() : userRepo.findProfileById(user.id());

        Map<String, Object> result = new HashMap<>();
        result.put("loggedIn", profile.isPresent());
        result.put("user", profile.orElse(null));
        return result;
    }

    // ------------------------------------------------------------------ helpers
    private void validatePassword(String password) {
        if (password.length() < 8 || password.length() > 72) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Password must be 8 to 72 characters long");
        }
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Password must contain at least one letter and one number");
        }
    }

    /**
     * The JWT is stored in a cookie that is:
     *   HttpOnly  -> JavaScript can not read it (protects against XSS token theft)
     *   SameSite=Strict -> other websites can not make the browser send it (protects against CSRF)
     *   Secure    -> only sent over HTTPS (turn on with app.jwt.cookie-secure=true)
     */
    private void addTokenCookie(HttpServletResponse response, String value, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(JwtService.COOKIE_NAME, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/")
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
