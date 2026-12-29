package com.college.events.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.college.events.exception.ApiException;
import com.college.events.model.AuthUser;
import com.college.events.model.Event;
import com.college.events.repository.EventRepository;
import com.college.events.util.AuthUtil;

import jakarta.servlet.http.HttpServletRequest;

/** Event list and event details for everyone. URLs start with /api/events */
@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventRepository eventRepo;

    public EventController(EventRepository eventRepo) {
        this.eventRepo = eventRepo;
    }

    // GET /api/events  -> approved (and cancelled) events, no login needed
    @GetMapping
    public List<Event> getPublicEvents() {
        return eventRepo.findPublic();
    }

    // GET /api/events/5  -> details of one event
    @GetMapping("/{id}")
    public Event getEvent(@PathVariable("id") int id, HttpServletRequest request) {
        Event event = eventRepo.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Event not found"));

        // Students must not see events that are still pending approval
        AuthUser user = AuthUtil.getUser(request);
        boolean isAdmin = user != null && "ADMIN".equals(user.role());
        if ("PENDING".equals(event.status()) && !isAdmin) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Event not found");
        }
        return event;
    }
}
