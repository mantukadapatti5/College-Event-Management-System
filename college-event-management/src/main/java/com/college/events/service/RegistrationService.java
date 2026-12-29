package com.college.events.service;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.college.events.exception.ApiException;
import com.college.events.model.Event;
import com.college.events.model.Registration;
import com.college.events.repository.RegistrationRepository;

/**
 * The rules for registering for an event. Used by both the free registration
 * (RegistrationController) and the paid registration (PaymentService).
 */
@Service
public class RegistrationService {

    private final RegistrationRepository regRepo;
    private final NotificationService notificationService;

    public RegistrationService(RegistrationRepository regRepo, NotificationService notificationService) {
        this.regRepo = regRepo;
        this.notificationService = notificationService;
    }

    /** Throws an error (with a clear message) if this student can not register for this event now. */
    public void ensureEligible(int userId, Event event) {
        if ("CANCELLED".equals(event.status())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "This event has been cancelled");
        }
        if (!"APPROVED".equals(event.status())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "This event is not open for registration");
        }
        if (event.eventDate().isBefore(LocalDate.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "This event is over. Registration is closed");
        }
        if (event.registrationDeadline() != null && LocalDate.now().isAfter(event.registrationDeadline())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The registration deadline for this event has passed");
        }
        if (regRepo.exists(userId, event.id())) {
            throw new ApiException(HttpStatus.CONFLICT, "You have already registered for this event");
        }
        if (event.registeredCount() >= event.maxParticipants()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Sorry, this event is full");
        }
    }

    public boolean isPaid(Event event) {
        return event.registrationFee() != null && event.registrationFee().compareTo(BigDecimal.ZERO) > 0;
    }

    /**
     * Saves the registration and sends the confirmation notification.
     * paymentId is null for free events; for paid events it is the id of the VERIFIED payment.
     * Returns the registration id.
     */
    public int register(int userId, Event event, Integer paymentId) {
        regRepo.create(userId, event.id(), paymentId);
        Registration saved = regRepo.findByUserAndEvent(userId, event.id())
                .orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Registration could not be saved"));
        notificationService.registrationConfirmed(userId, event, saved.id(), paymentId != null);
        return saved.id();
    }
}
