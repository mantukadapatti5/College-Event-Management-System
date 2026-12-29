package com.college.events.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One row of the "events" table.
 * registeredCount is calculated by the query (number of students registered).
 * registrationFee = 0 means the event is free.
 */
public record Event(Integer id, String title, String description, String category,
                    LocalDate eventDate, String eventTime, String venue, String organizer,
                    Integer maxParticipants, BigDecimal registrationFee,
                    LocalDate registrationDeadline, String status, Integer registeredCount) {
}
