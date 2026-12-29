package com.college.events.model;

/** JSON sent from the demo payment screen (only works in demo mode). */
public record DemoPayRequest(String orderId, Boolean success) {
}
