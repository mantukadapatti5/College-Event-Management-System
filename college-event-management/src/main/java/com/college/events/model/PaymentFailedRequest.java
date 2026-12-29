package com.college.events.model;

/** JSON sent when the gateway reports a failed payment. */
public record PaymentFailedRequest(String orderId, String reason) {
}
