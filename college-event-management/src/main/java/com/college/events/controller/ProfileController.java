package com.college.events.controller;

import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.college.events.exception.ApiException;
import com.college.events.model.AuthUser;
import com.college.events.model.ProfileUpdateRequest;
import com.college.events.model.UserProfile;
import com.college.events.repository.DepartmentRepository;
import com.college.events.repository.UserRepository;
import com.college.events.util.AuthUtil;

import jakarta.servlet.http.HttpServletRequest;

/**
 * A user can see and edit ONLY HIS OWN profile.
 * The user id always comes from the JWT token - never from the URL or the request body -
 * so a student can not read or change somebody else's profile.
 */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private static final Pattern NAME = Pattern.compile("^[A-Za-z][A-Za-z .'-]{1,99}$");
    private static final Pattern PHONE = Pattern.compile("^[6-9][0-9]{9}$");

    private final UserRepository userRepo;
    private final DepartmentRepository departmentRepo;

    public ProfileController(UserRepository userRepo, DepartmentRepository departmentRepo) {
        this.userRepo = userRepo;
        this.departmentRepo = departmentRepo;
    }

    // GET /api/profile
    @GetMapping
    public UserProfile myProfile(HttpServletRequest request) {
        AuthUser user = AuthUtil.requireLogin(request);
        return userRepo.findProfileById(user.id())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Profile not found"));
    }

    // PUT /api/profile  -> students can change name, phone, semester and department
    @PutMapping
    public UserProfile updateProfile(@RequestBody ProfileUpdateRequest req, HttpServletRequest request) {
        AuthUser user = AuthUtil.requireStudent(request);

        if (req.name() == null || !NAME.matcher(req.name().trim()).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Name can contain only letters, spaces, dot, hyphen and apostrophe");
        }
        if (req.semester() == null || req.semester() < 1 || req.semester() > 8) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Semester must be between 1 and 8");
        }
        if (req.departmentId() == null || !departmentRepo.exists(req.departmentId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Please select a valid department");
        }
        String phone = (req.phone() == null || req.phone().trim().isEmpty()) ? null : req.phone().trim();
        if (phone != null && !PHONE.matcher(phone).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Phone number must be 10 digits");
        }

        userRepo.updateStudentProfile(user.id(), req.name().trim(), phone, req.semester(), req.departmentId());
        return myProfile(request);
    }
}
