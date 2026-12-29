package com.college.events.controller;

import java.util.List;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import com.college.events.exception.ApiException;
import com.college.events.model.DepartmentSummary;
import com.college.events.model.StudentInfo;
import com.college.events.model.StudentSuggestion;
import com.college.events.repository.UserRepository;
import com.college.events.util.AuthUtil;

import jakarta.servlet.http.HttpServletRequest;

/** Admin: student search, department-wise student lists and counts. */
@RestController
@RequestMapping("/api/admin")
public class AdminStudentController {

    // Only these characters are allowed in a search: letters, digits, space, dot, hyphen, apostrophe
    private static final Pattern SEARCH = Pattern.compile("^[A-Za-z0-9 .'-]{1,50}$");
    private static final Pattern DEPARTMENT_CODE = Pattern.compile("^[A-Za-z]{2,10}$");

    private final UserRepository userRepo;

    public AdminStudentController(UserRepository userRepo) {
        this.userRepo = userRepo;
    }

    // GET /api/admin/students?q=rahul&department=CSE&semester=6   (every parameter is optional)
    @GetMapping("/students")
    public List<StudentInfo> students(@RequestParam(value = "q", required = false) String q,
                                      @RequestParam(value = "department", required = false) String department,
                                      @RequestParam(value = "semester", required = false) Integer semester,
                                      HttpServletRequest request) {
        AuthUtil.requireAdmin(request);

        String search = cleanSearch(q);
        String deptCode = null;
        if (department != null && !department.trim().isEmpty() && !"ALL".equalsIgnoreCase(department.trim())) {
            if (!DEPARTMENT_CODE.matcher(department.trim()).matches()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid department");
            }
            deptCode = department.trim().toUpperCase();
        }
        if (semester != null && (semester < 1 || semester > 8)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Semester must be between 1 and 8");
        }

        return userRepo.searchStudents(search, deptCode, semester);
    }

    // DELETE /api/admin/students/5
    @DeleteMapping("/students/{id}")
    public Map<String, String> deleteStudent(@PathVariable("id") int id,
                                             HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        if (!userRepo.deleteStudent(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Student not found");
        }
        return Map.of("message", "Student deleted");
    }

    // GET /api/admin/students/suggest?q=ra   -> up to 8 suggestions while the admin is typing
    @GetMapping("/students/suggest")
    public List<StudentSuggestion> suggest(@RequestParam(value = "q", required = false) String q,
                                           HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        String search = cleanSearch(q);
        if (search == null) {
            return List.of();
        }
        return userRepo.suggestStudents(search);
    }

    // GET /api/admin/departments/summary  -> every department with its number of students
    @GetMapping("/departments/summary")
    public List<DepartmentSummary> departmentSummary(HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        return userRepo.departmentSummary();
    }

    // Returns the trimmed search text, null if empty, or an error if it contains strange characters
    private String cleanSearch(String q) {
        if (q == null || q.trim().isEmpty()) {
            return null;
        }
        String text = q.trim();
        if (!SEARCH.matcher(text).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Search can contain only letters, numbers, spaces, dot, hyphen and apostrophe (max 50 characters)");
        }
        return text;
    }
}
