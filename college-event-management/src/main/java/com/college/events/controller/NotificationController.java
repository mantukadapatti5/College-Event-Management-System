package com.college.events.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.college.events.model.AuthUser;
import com.college.events.repository.NotificationRepository;
import com.college.events.service.NotificationStreamService;
import com.college.events.util.AuthUtil;

import jakarta.servlet.http.HttpServletRequest;

/** A student's notifications. Every query uses the user id from the JWT, so students see only their own. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationRepository notificationRepo;
    private final NotificationStreamService streamService;

    public NotificationController(NotificationRepository notificationRepo, NotificationStreamService streamService) {
        this.notificationRepo = notificationRepo;
        this.streamService = streamService;
    }

    // GET /api/notifications?limit=30  -> latest notifications + the unread count
    @GetMapping
    public Map<String, Object> list(@RequestParam(value = "limit", defaultValue = "30") int limit,
                                    HttpServletRequest request) {
        AuthUser user = AuthUtil.requireLogin(request);
        int safeLimit = Math.max(1, Math.min(limit, 100));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("unreadCount", notificationRepo.countUnread(user.id()));
        result.put("notifications", notificationRepo.findByUser(user.id(), safeLimit));
        return result;
    }

    // PUT /api/notifications/8/read  -> mark one notification as read
    // The SQL has "AND user_id = ?", so a student can only change his OWN notifications.
    @PutMapping("/{id}/read")
    public Map<String, Object> markRead(@PathVariable("id") int id, HttpServletRequest request) {
        AuthUser user = AuthUtil.requireLogin(request);
        notificationRepo.markRead(id, user.id());
        return Map.of("unreadCount", notificationRepo.countUnread(user.id()));
    }

    // PUT /api/notifications/read-all
    @PutMapping("/read-all")
    public Map<String, Object> markAllRead(HttpServletRequest request) {
        AuthUser user = AuthUtil.requireLogin(request);
        notificationRepo.markAllRead(user.id());
        return Map.of("unreadCount", 0);
    }

    // GET /api/notifications/stream  -> real-time connection (Server-Sent Events)
    @GetMapping(value = "/stream", produces = "text/event-stream")
    public SseEmitter stream(HttpServletRequest request) {
        AuthUser user = AuthUtil.requireLogin(request);
        return streamService.subscribe(user.id());
    }
}
