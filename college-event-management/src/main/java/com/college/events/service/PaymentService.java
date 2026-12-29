package com.college.events.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.college.events.exception.ApiException;
import com.college.events.model.AuthUser;
import com.college.events.model.DemoPayRequest;
import com.college.events.model.Event;
import com.college.events.model.PaymentFailedRequest;
import com.college.events.model.PaymentRecord;
import com.college.events.model.Registration;
import com.college.events.model.UserProfile;
import com.college.events.model.VerifyPaymentRequest;
import com.college.events.repository.EventRepository;
import com.college.events.repository.PaymentRepository;
import com.college.events.repository.RegistrationRepository;
import com.college.events.repository.UserRepository;
import com.college.events.util.CryptoUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Online payments with Razorpay.
 *
 * THE FLOW (the browser is never trusted):
 *   1. createOrder   - server asks Razorpay to create an order for the exact event fee.
 *   2. (browser)     - student pays inside the Razorpay popup.
 *   3. verify        - browser sends order_id, payment_id, signature. The SERVER recalculates
 *                      HMAC-SHA256(order_id|payment_id, secret) and compares. Only if it matches
 *                      is the payment marked SUCCESS and the registration confirmed.
 *   4. webhook       - optional: Razorpay calls us directly (covers the case where the browser
 *                      was closed after paying).
 *
 * DEMO MODE: if no Razorpay keys are configured, step 1 and 2 are simulated on our own server
 * (a fake order id and a fake payment screen). Step 3 still runs the SAME signature check.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final String RAZORPAY_ORDERS_URL = "https://api.razorpay.com/v1/orders";
    private static final String RAZORPAY_PAYMENTS_URL = "https://api.razorpay.com/v1/payments/";
    private static final String DEMO_SECRET = "demo-secret-only-used-when-no-razorpay-keys-are-set";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PaymentRepository paymentRepo;
    private final EventRepository eventRepo;
    private final UserRepository userRepo;
    private final RegistrationRepository regRepo;
    private final RegistrationService registrationService;
    private final TransactionTemplate tx;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;

    public PaymentService(PaymentRepository paymentRepo, EventRepository eventRepo, UserRepository userRepo,
                          RegistrationRepository regRepo, RegistrationService registrationService,
                          TransactionTemplate tx, ObjectMapper mapper,
                          @Value("${razorpay.key-id:}") String keyId,
                          @Value("${razorpay.key-secret:}") String keySecret,
                          @Value("${razorpay.webhook-secret:}") String webhookSecret) {
        this.paymentRepo = paymentRepo;
        this.eventRepo = eventRepo;
        this.userRepo = userRepo;
        this.regRepo = regRepo;
        this.registrationService = registrationService;
        this.tx = tx;
        this.mapper = mapper;
        this.keyId = keyId.trim();
        this.keySecret = keySecret.trim();
        this.webhookSecret = webhookSecret.trim();

        if (isDemoMode()) {
            log.warn("=====================================================================");
            log.warn(" Razorpay keys are NOT set -> running in DEMO PAYMENT MODE.");
            log.warn(" No real money is used. Set razorpay.key-id and razorpay.key-secret");
            log.warn(" in application.properties to use the real Razorpay gateway.");
            log.warn("=====================================================================");
        }
    }

    public boolean isDemoMode() {
        return keyId.isEmpty() || keySecret.isEmpty();
    }

    // The secret used to check signatures. In demo mode a built-in secret is used.
    private String signingSecret() {
        return isDemoMode() ? DEMO_SECRET : keySecret;
    }

    // ====================================================================== 1. create order
    public Map<String, Object> createOrder(AuthUser user, int eventId) {
        Event event = eventRepo.findById(eventId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Event not found"));

        registrationService.ensureEligible(user.id(), event);   // also blocks "already registered"

        if (!registrationService.isPaid(event)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "This event is free. Use the normal Register button.");
        }
        if (paymentRepo.hasSuccessfulPayment(user.id(), eventId)) {
            throw new ApiException(HttpStatus.CONFLICT, "You have already paid for this event");
        }

        UserProfile profile = userRepo.findProfileById(user.id())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Please login again"));
        if (profile.usn() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Only students can pay for events");
        }

        // Re-use an unpaid order from the last 30 minutes (avoids creating many orders by double clicks)
        PaymentRecord payment = paymentRepo.findReusablePending(user.id(), eventId, event.registrationFee())
                .orElseGet(() -> createNewOrder(profile, event));

        Map<String, Object> order = new LinkedHashMap<>();
        order.put("orderId", payment.orderId());
        order.put("amount", toPaise(payment.amount()));       // Razorpay works in paise (Rs. 1 = 100 paise)
        order.put("currency", "INR");
        order.put("keyId", isDemoMode() ? "demo" : keyId);    // the PUBLIC key id only - never the secret
        order.put("eventTitle", event.title());
        order.put("studentName", profile.name());
        order.put("email", profile.email());
        order.put("demoMode", isDemoMode());
        return order;
    }

    private PaymentRecord createNewOrder(UserProfile profile, Event event) {
        BigDecimal fee = event.registrationFee();
        String orderId;
        if (isDemoMode()) {
            orderId = "order_demo_" + randomHex(12);
        } else {
            orderId = createRazorpayOrder(toPaise(fee), "ev" + event.id() + "_u" + profile.id() + "_" + System.currentTimeMillis(),
                    event.id(), profile.usn());
        }
        paymentRepo.create(orderId, profile.id(), profile.usn(), event.id(), event.title(), fee);
        return paymentRepo.findByOrderId(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not save the payment"));
    }

    // Calls the Razorpay Orders API. The amount comes from OUR database, never from the browser.
    private String createRazorpayOrder(long paise, String receipt, int eventId, String usn) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("amount", paise);
            body.put("currency", "INR");
            body.put("receipt", receipt.length() > 40 ? receipt.substring(0, 40) : receipt);
            body.put("notes", Map.of("event_id", String.valueOf(eventId), "usn", usn));

            String auth = Base64.getEncoder().encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(RAZORPAY_ORDERS_URL))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Basic " + auth)
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.error("Razorpay order creation failed. HTTP {} - {}", response.statusCode(), response.body());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "Payment gateway error. Please try again later.");
            }
            String orderId = mapper.readTree(response.body()).path("id").asText();
            if (orderId.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "Payment gateway error. Please try again later.");
            }
            return orderId;
        } catch (IOException e) {
            log.error("Could not reach Razorpay: {}", e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Could not reach the payment gateway. Check your internet connection.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Payment was interrupted. Please try again.");
        }
    }

    // ====================================================================== 3. verify (the important one)
    public Map<String, Object> verify(AuthUser user, VerifyPaymentRequest req) {
        if (isBlank(req.orderId()) || isBlank(req.paymentId()) || isBlank(req.signature())
                || req.orderId().length() > 60 || req.paymentId().length() > 60 || req.signature().length() > 200) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid payment details");
        }

        PaymentRecord payment = paymentRepo.findByOrderId(req.orderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Payment order not found"));

        if (!payment.userId().equals(user.id())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This payment does not belong to you");
        }

        // Pressing the button twice (or a repeated request) must not charge / register twice
        if ("SUCCESS".equals(payment.status())) {
            Event paidEvent = null;
            Integer registrationId = null;
            if (payment.eventId() != null) {
                paidEvent = eventRepo.findById(payment.eventId()).orElse(null);
                registrationId = regRepo.findByUserAndEvent(payment.userId(), payment.eventId())
                        .map(Registration::id).orElse(null);
            }
            return confirmation(payment, paidEvent, registrationId, payment.paymentId());
        }

        // ---- signature check: the server recalculates the signature itself ----
        String expected = CryptoUtil.hmacSha256Hex(signingSecret(), req.orderId() + "|" + req.paymentId());
        if (!CryptoUtil.constantTimeEquals(expected, req.signature())) {
            paymentRepo.markFailed(payment.id(), "Signature verification failed");
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Payment verification failed. If money was deducted, it will be refunded by the gateway. Please contact the admin.");
        }

        if (!isDemoMode()) {
            verifyRazorpayPayment(payment, req.paymentId());
        }

        return completeSuccess(req.orderId(), req.paymentId(), req.signature());
    }

    // Re-check the payment with Razorpay so the browser cannot invent a successful payment
    // or use a different captured payment for this order.
    private void verifyRazorpayPayment(PaymentRecord payment, String paymentId) {
        try {
            String auth = Base64.getEncoder().encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(RAZORPAY_PAYMENTS_URL + paymentId))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Basic " + auth)
                    .GET()
                    .build();

            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.error("Razorpay payment verification failed. HTTP {} - {}", response.statusCode(), response.body());
                throw new ApiException(HttpStatus.BAD_GATEWAY,
                        "Could not verify the payment with the gateway. Please try again.");
            }

            JsonNode gatewayPayment = mapper.readTree(response.body());
            if (!"captured".equals(gatewayPayment.path("status").asText())
                    || !payment.orderId().equals(gatewayPayment.path("order_id").asText())
                    || gatewayPayment.path("amount").asLong(-1) != toPaise(payment.amount())
                    || !"INR".equals(gatewayPayment.path("currency").asText())) {
                paymentRepo.markFailed(payment.id(), "Gateway payment details did not match the order");
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Payment verification failed: gateway payment details do not match this order.");
            }
        } catch (IOException e) {
            log.error("Could not verify payment {} with Razorpay: {}", paymentId, e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Could not reach the payment gateway. Please try again.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Payment verification was interrupted. Please try again.");
        }
    }

    /**
     * Marks the payment SUCCESS and confirms the registration - both inside ONE database
     * transaction (either both happen or none). The payment row is locked (FOR UPDATE) so
     * two requests at the same moment cannot do it twice.
     */
    private Map<String, Object> completeSuccess(String orderId, String razorpayPaymentId, String signature) {
        try {
            return tx.execute(status -> {
                PaymentRecord payment = paymentRepo.findByOrderIdForUpdate(orderId)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Payment order not found"));

                if (payment.eventId() == null) {
                    throw new ApiException(HttpStatus.CONFLICT,
                            "This event no longer exists. Please contact the admin about a refund.");
                }
                Event event = eventRepo.findById(payment.eventId())
                        .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
                                "This event no longer exists. Please contact the admin about a refund."));

                if (!"SUCCESS".equals(payment.status())) {
                    paymentRepo.markSuccess(payment.id(), razorpayPaymentId, signature);
                }

                Optional<Registration> existing = regRepo.findByUserAndEvent(payment.userId(), payment.eventId());
                int registrationId;
                if (existing.isPresent()) {
                    registrationId = existing.get().id();
                } else {
                    registrationId = registrationService.register(payment.userId(), event, payment.id());
                }
                return confirmation(payment, event, registrationId, razorpayPaymentId);
            });
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "A successful payment for this event already exists. Please contact the admin if money was deducted twice.");
        }
    }

    // The "registration confirmation" sent back to the browser
    private Map<String, Object> confirmation(PaymentRecord payment, Event event, Integer registrationId, String paymentId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "SUCCESS");
        result.put("message", "Payment verified. Your registration is confirmed!");
        result.put("registrationId", registrationId);
        result.put("eventTitle", payment.eventTitle());
        result.put("eventDate", event == null ? null : event.eventDate().toString());
        result.put("venue", event == null ? null : event.venue());
        result.put("amount", payment.amount());
        result.put("paymentId", paymentId);
        result.put("orderId", payment.orderId());
        return result;
    }

    // ====================================================================== failed / cancelled payment
    public Map<String, String> markFailed(AuthUser user, PaymentFailedRequest req) {
        if (isBlank(req.orderId()) || req.orderId().length() > 60) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid order");
        }
        PaymentRecord payment = paymentRepo.findByOrderId(req.orderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Payment order not found"));
        if (!payment.userId().equals(user.id())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This payment does not belong to you");
        }
        if ("PENDING".equals(payment.status())) {
            String reason = isBlank(req.reason()) ? "Payment failed" : req.reason().trim();
            paymentRepo.markFailed(payment.id(), reason.length() > 250 ? reason.substring(0, 250) : reason);
        }
        return Map.of("message", "Payment marked as failed. You can try again.");
    }

    // ====================================================================== demo mode only
    public Map<String, Object> demoPay(AuthUser user, DemoPayRequest req) {
        if (!isDemoMode()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Demo payment is disabled because Razorpay keys are configured");
        }
        if (isBlank(req.orderId()) || req.orderId().length() > 60) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid order");
        }
        PaymentRecord payment = paymentRepo.findByOrderId(req.orderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Payment order not found"));
        if (!payment.userId().equals(user.id())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This payment does not belong to you");
        }

        if (!Boolean.TRUE.equals(req.success())) {
            markFailed(user, new PaymentFailedRequest(req.orderId(), "Demo payment failed (simulated)"));
            Map<String, Object> failed = new LinkedHashMap<>();
            failed.put("status", "FAILED");
            failed.put("message", "Payment failed (simulated). You can try again.");
            return failed;
        }

        // Pretend to be the gateway: create a payment id + a valid signature, then run the NORMAL verify
        String fakePaymentId = "pay_demo_" + randomHex(12);
        String signature = CryptoUtil.hmacSha256Hex(DEMO_SECRET, req.orderId() + "|" + fakePaymentId);
        return verify(user, new VerifyPaymentRequest(req.orderId(), fakePaymentId, signature));
    }

    // ====================================================================== 4. webhook (optional)
    /** Razorpay calls this by itself. The request is trusted ONLY if its signature is valid. */
    public Map<String, String> handleWebhook(String rawBody, String signatureHeader) {
        if (webhookSecret.isEmpty()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Webhook is not configured");
        }
        String expected = CryptoUtil.hmacSha256Hex(webhookSecret, rawBody);
        if (!CryptoUtil.constantTimeEquals(expected, signatureHeader)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid webhook signature");
        }

        try {
            JsonNode root = mapper.readTree(rawBody);
            String eventName = root.path("event").asText();
            JsonNode entity = root.path("payload").path("payment").path("entity");
            String orderId = entity.path("order_id").asText();
            String paymentId = entity.path("id").asText();

            Optional<PaymentRecord> found = orderId.isEmpty() ? Optional.empty() : paymentRepo.findByOrderId(orderId);
            if (found.isEmpty()) {
                return Map.of("status", "ignored");
            }
            PaymentRecord payment = found.get();

            if ("payment.captured".equals(eventName) || "order.paid".equals(eventName)) {
                // the amount paid must match the amount we asked for
                if (entity.path("amount").asLong() != toPaise(payment.amount())) {
                    log.warn("Webhook amount mismatch for order {}", orderId);
                    return Map.of("status", "ignored");
                }
                if (!"SUCCESS".equals(payment.status())) {
                    completeSuccess(orderId, paymentId, "webhook");
                }
            } else if ("payment.failed".equals(eventName) && "PENDING".equals(payment.status())) {
                paymentRepo.markFailed(payment.id(), "Payment failed (reported by gateway)");
            }
            return Map.of("status", "ok");
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid webhook data");
        }
    }

    // ====================================================================== helpers
    // Rs. 100.50  ->  10050 paise
    private long toPaise(BigDecimal rupees) {
        return rupees.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private String randomHex(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) {
            sb.append(String.format("%02x", x));
        }
        return sb.toString();
    }

    private boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
