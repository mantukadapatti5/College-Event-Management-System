package com.college.events.service;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.college.events.repository.NotificationRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * REAL-TIME notifications using Server-Sent Events (SSE).
 *
 * The browser opens ONE long-lived connection to /api/notifications/stream.
 * Whenever a new notification is stored, the server pushes a small message
 * through that connection and the bell icon updates immediately - no page refresh.
 */
@Service
public class NotificationStreamService {

    // userId -> all open browser tabs of that user
    private final Map<Integer, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    private final NotificationRepository notificationRepo;
    private final ObjectMapper mapper;

    public NotificationStreamService(NotificationRepository notificationRepo, ObjectMapper mapper) {
        this.notificationRepo = notificationRepo;
        this.mapper = mapper;
    }

    /** Called when a student's browser connects. */
    public SseEmitter subscribe(int userId) {
        SseEmitter emitter = new SseEmitter(30L * 60 * 1000);   // 30 minutes, then the browser reconnects itself
        emitters.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>()).add(emitter);

        emitter.onCompletion(() -> removeEmitter(userId, emitter));
        emitter.onTimeout(() -> removeEmitter(userId, emitter));
        emitter.onError(error -> removeEmitter(userId, emitter));

        send(userId, emitter, "init");   // tells the browser the current unread count
        return emitter;
    }

    /** Tell one student's open tabs that something new arrived. */
    public void pushToUser(int userId) {
        List<SseEmitter> list = emitters.get(userId);
        if (list == null) {
            return;
        }
        for (SseEmitter emitter : list) {
            send(userId, emitter, "notification");
        }
    }

    /** Tell every connected student (used after a bulk insert such as "new event published"). */
    public void pushToAllConnected() {
        for (Integer userId : emitters.keySet()) {
            pushToUser(userId);
        }
    }

    private void send(int userId, SseEmitter emitter, String eventName) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("unread", notificationRepo.countUnread(userId));
            notificationRepo.findLatestUnread(userId).ifPresent(n -> {
                payload.put("title", n.title());
                payload.put("message", n.message());
            });
            emitter.send(SseEmitter.event().name(eventName).data(mapper.writeValueAsString(payload)));
        } catch (IOException | RuntimeException e) {
            removeEmitter(userId, emitter);   // connection is closed - forget it
        }
    }

    private void removeEmitter(int userId, SseEmitter emitter) {
        List<SseEmitter> list = emitters.get(userId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                emitters.remove(userId);
            }
        }
    }
}
