package com.college.events.model;

/** JSON sent by the browser after the gateway says "paid". The server verifies the signature. */
public record VerifyPaymentRequest(String orderId, String paymentId, String signature) {
}
