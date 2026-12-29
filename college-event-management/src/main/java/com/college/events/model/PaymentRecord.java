package com.college.events.model;

import java.math.BigDecimal;

/** A payment row used inside the server while creating / verifying a payment. */
public record PaymentRecord(Integer id, String orderId, String paymentId, Integer userId,
                            String usn, Integer eventId, String eventTitle,
                            BigDecimal amount, String status) {
}
