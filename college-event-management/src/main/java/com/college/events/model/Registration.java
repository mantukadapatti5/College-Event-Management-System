package com.college.events.model;

/** One row of the "registrations" table. */
public record Registration(Integer id, Integer userId, Integer eventId,
                           Boolean attended, Integer paymentId) {
}
