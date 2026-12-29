package com.college.events.model;

import java.math.BigDecimal;

/** A payment row shown to the student (history) or the admin (monitoring). */
public record PaymentInfo(Integer id, String orderId, String paymentId, String studentName,
                          String usn, Integer eventId, String eventTitle, BigDecimal amount,
                          String currency, String status, String failureReason,
                          String createdAt, String paidAt) {
}
