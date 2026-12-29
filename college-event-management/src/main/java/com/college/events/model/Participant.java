package com.college.events.model;

import java.math.BigDecimal;

/** What the admin sees in the participants list of an event. */
public record Participant(Integer registrationId, Integer userId, String name, String usn,
                          String email, String department, Integer semester,
                          String registeredAt, Boolean attended, BigDecimal amountPaid) {
}
