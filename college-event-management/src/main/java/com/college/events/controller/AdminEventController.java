package com.college.events.controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.college.events.exception.ApiException;
import com.college.events.model.Event;
import com.college.events.model.Participant;
import com.college.events.repository.EventRepository;
import com.college.events.repository.RegistrationRepository;
import com.college.events.repository.UserRepository;
import com.college.events.service.NotificationService;
import com.college.events.util.AuthUtil;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Admin: dashboard numbers, event management (CRUD, approve, cancel), participants and attendance.
 * Every method first calls AuthUtil.requireAdmin(request), so students are blocked.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminEventController {

    private final EventRepository eventRepo;
    private final UserRepository userRepo;
    private final RegistrationRepository regRepo;
    private final NotificationService notificationService;

    public AdminEventController(EventRepository eventRepo, UserRepository userRepo,
                                RegistrationRepository regRepo, NotificationService notificationService) {
        this.eventRepo = eventRepo;
        this.userRepo = userRepo;
        this.regRepo = regRepo;
        this.notificationService = notificationService;
    }

    // ---------------------------------------------------------------- dashboard
    // GET /api/admin/stats
    @GetMapping("/stats")
    public Map<String, Integer> stats(HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        Map<String, Integer> stats = new LinkedHashMap<>();
        stats.put("totalEvents", eventRepo.countAll());
        stats.put("approvedEvents", eventRepo.countByStatus("APPROVED"));
        stats.put("pendingEvents", eventRepo.countByStatus("PENDING"));
        stats.put("totalStudents", userRepo.countStudents());
        stats.put("totalRegistrations", regRepo.countAll());
        stats.put("totalAttended", regRepo.countAttended());
        return stats;
    }

    // ------------------------------------------------------------------- events (CRUD)
    // GET /api/admin/events  -> all events (approved + pending + cancelled)
    @GetMapping("/events")
    public List<Event> allEvents(HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        return eventRepo.findAll();
    }

    // POST /api/admin/events  -> create (starts as PENDING)
    @PostMapping("/events")
    public Map<String, String> createEvent(@RequestBody Event event, HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        eventRepo.create(cleanAndValidate(event));
        return Map.of("message", "Event created. Click 'Approve' to publish it to students.");
    }

    // PUT /api/admin/events/5  -> update (registered students are notified if date / time / venue changed)
    @PutMapping("/events/{id}")
    public Map<String, String> updateEvent(@PathVariable("id") int id, @RequestBody Event event,
                                           HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        Event before = findEvent(id);
        eventRepo.update(id, cleanAndValidate(event));
        notificationService.eventUpdated(before, findEvent(id));
        return Map.of("message", "Event updated");
    }

    // PUT /api/admin/events/5/status?value=APPROVED   (or PENDING to hide it, or CANCELLED)
    @PutMapping("/events/{id}/status")
    public Map<String, String> changeStatus(@PathVariable("id") int id, @RequestParam("value") String value,
                                            HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        Event before = findEvent(id);
        if (!"APPROVED".equals(value) && !"PENDING".equals(value) && !"CANCELLED".equals(value)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Status must be APPROVED, PENDING or CANCELLED");
        }
        eventRepo.updateStatus(id, value);
        Event after = findEvent(id);

        if ("APPROVED".equals(value) && !"APPROVED".equals(before.status())) {
            notificationService.eventPublished(after);                 // every student is told
            return Map.of("message", "Event approved and published. Students have been notified.");
        }
        if ("CANCELLED".equals(value) && "APPROVED".equals(before.status())) {
            notificationService.eventCancelled(after);                 // registered students are told
            return Map.of("message", "Event cancelled. Registered students have been notified.");
        }
        return Map.of("message", "Event status changed to " + value);
    }

    // DELETE /api/admin/events/5
    @DeleteMapping("/events/{id}")
    public Map<String, String> deleteEvent(@PathVariable("id") int id, HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        Event event = findEvent(id);
        // an upcoming published event that disappears counts as a cancellation
        if ("APPROVED".equals(event.status()) && !event.eventDate().isBefore(LocalDate.now())) {
            notificationService.eventCancelled(event);
        }
        eventRepo.delete(id);
        return Map.of("message", "Event deleted");
    }

    // ------------------------------------------------------- participants + attendance
    // GET /api/admin/events/5/participants
    @GetMapping("/events/{id}/participants")
    public List<Participant> participants(@PathVariable("id") int id, HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        findEvent(id);
        return regRepo.findParticipants(id);
    }

    // PUT /api/admin/registrations/12/attendance?present=true
    @PutMapping("/registrations/{id}/attendance")
    public Map<String, String> markAttendance(@PathVariable("id") int id, @RequestParam("present") boolean present,
                                              HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        regRepo.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Registration not found"));
        regRepo.setAttended(id, present);
        return Map.of("message", present ? "Marked present" : "Marked absent");
    }

    // GET /api/admin/events/5/participants/csv  -> downloads an Excel-readable file
    @GetMapping("/events/{id}/participants/csv")
    public ResponseEntity<String> downloadCsv(@PathVariable("id") int id, HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        findEvent(id);

        StringBuilder sb = new StringBuilder("Name,USN,Email,Department,Semester,Registered On,Fee Paid,Attendance\n");
        for (Participant p : regRepo.findParticipants(id)) {
            sb.append(csv(p.name())).append(',')
              .append(csv(p.usn())).append(',')
              .append(csv(p.email())).append(',')
              .append(csv(p.department())).append(',')
              .append(p.semester() == null ? "" : p.semester()).append(',')
              .append(csv(p.registeredAt())).append(',')
              .append(p.amountPaid() == null ? "Free" : p.amountPaid().toPlainString()).append(',')
              .append(Boolean.TRUE.equals(p.attended()) ? "Present" : "Absent")
              .append('\n');
        }

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=participants_event_" + id + ".csv")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(sb.toString());
    }

    // ================================================================ helper methods
    private Event findEvent(int id) {
        return eventRepo.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Event not found"));
    }

    // Checks the fields, trims the text and sets default values
    private Event cleanAndValidate(Event e) {
        String title = trimOrNull(e.title());
        String venue = trimOrNull(e.venue());
        if (title == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Event title is required");
        }
        if (venue == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Venue is required");
        }
        if (e.eventDate() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Event date is required");
        }
        if (title.length() > 150 || venue.length() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Title (max 150) or venue (max 100) is too long");
        }

        String description = trimOrNull(e.description());
        String category = trimOrNull(e.category());
        String organizer = trimOrNull(e.organizer());
        String time = trimOrNull(e.eventTime());
        if ((description != null && description.length() > 5000) || (category != null && category.length() > 50)
                || (organizer != null && organizer.length() > 100) || (time != null && time.length() > 20)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "One of the fields is too long");
        }

        int max = (e.maxParticipants() == null) ? 100 : e.maxParticipants();
        if (max < 1 || max > 100000) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Maximum participants must be between 1 and 100000");
        }

        BigDecimal fee = (e.registrationFee() == null) ? BigDecimal.ZERO : e.registrationFee();
        if (fee.compareTo(BigDecimal.ZERO) < 0 || fee.compareTo(new BigDecimal("100000")) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Registration fee must be between 0 and 100000");
        }
        fee = fee.setScale(2, RoundingMode.HALF_UP);

        LocalDate deadline = e.registrationDeadline();
        if (deadline != null && deadline.isAfter(e.eventDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Registration deadline cannot be after the event date");
        }

        return new Event(null, title, description, category, e.eventDate(), time, venue, organizer,
                max, fee, deadline, null, null);
    }

    private String trimOrNull(String s) {
        return (s == null || s.trim().isEmpty()) ? null : s.trim();
    }

    // Wraps a value in quotes so commas inside names do not break the CSV
    private String csv(String value) {
        if (value == null) {
            return "";
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
