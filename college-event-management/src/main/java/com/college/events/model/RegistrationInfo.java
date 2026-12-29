package com.college.events.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What a student sees in "My Registrations" (registration + event + payment joined). */
public record RegistrationInfo(Integer id, Integer eventId, String eventTitle,
                               LocalDate eventDate, String venue, String eventStatus,
                               String registeredAt, Boolean attended,
                               BigDecimal amountPaid, String paymentRef) {
}
