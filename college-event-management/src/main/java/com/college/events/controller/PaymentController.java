package com.college.events.controller;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.college.events.exception.ApiException;
import com.college.events.model.AuthUser;
import com.college.events.model.CreateOrderRequest;
import com.college.events.model.DemoPayRequest;
import com.college.events.model.PaymentFailedRequest;
import com.college.events.model.PaymentInfo;
import com.college.events.model.VerifyPaymentRequest;
import com.college.events.repository.PaymentRepository;
import com.college.events.service.PaymentService;
import com.college.events.util.AuthUtil;

import jakarta.servlet.http.HttpServletRequest;

/** Student payment APIs + the Razorpay webhook. URLs start with /api/payments */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;
    private final PaymentRepository paymentRepo;

    public PaymentController(PaymentService paymentService, PaymentRepository paymentRepo) {
        this.paymentService = paymentService;
        this.paymentRepo = paymentRepo;
    }

    // POST /api/payments/create-order   {eventId}
    @PostMapping("/create-order")
    public Map<String, Object> createOrder(@RequestBody CreateOrderRequest req, HttpServletRequest request) {
        AuthUser user = AuthUtil.requireStudent(request);
        if (req.eventId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Event is required");
        }
        return paymentService.createOrder(user, req.eventId());
    }

    // POST /api/payments/verify   {orderId, paymentId, signature}   <- server checks the signature
    @PostMapping("/verify")
    public Map<String, Object> verify(@RequestBody VerifyPaymentRequest req, HttpServletRequest request) {
        AuthUser user = AuthUtil.requireStudent(request);
        return paymentService.verify(user, req);
    }

    // POST /api/payments/failed   {orderId, reason}
    @PostMapping("/failed")
    public Map<String, String> failed(@RequestBody PaymentFailedRequest req, HttpServletRequest request) {
        AuthUser user = AuthUtil.requireStudent(request);
        return paymentService.markFailed(user, req);
    }

    // POST /api/payments/demo-pay   {orderId, success}   (only works in demo mode)
    @PostMapping("/demo-pay")
    public Map<String, Object> demoPay(@RequestBody DemoPayRequest req, HttpServletRequest request) {
        AuthUser user = AuthUtil.requireStudent(request);
        return paymentService.demoPay(user, req);
    }

    // GET /api/payments/my   -> payment history of the logged-in student (only his own)
    @GetMapping("/my")
    public List<PaymentInfo> myPayments(HttpServletRequest request) {
        AuthUser user = AuthUtil.requireStudent(request);
        return paymentRepo.findByUser(user.id());
    }

    // POST /api/payments/webhook   <- called by Razorpay itself (no login; trusted only if the signature is valid)
    @PostMapping("/webhook")
    public Map<String, String> webhook(@RequestBody byte[] body,
                                       @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
        return paymentService.handleWebhook(new String(body, StandardCharsets.UTF_8), signature);
    }
}
