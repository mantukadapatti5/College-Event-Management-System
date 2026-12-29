package com.college.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.college.events.exception.ApiException;
import com.college.events.model.AuthUser;
import com.college.events.model.DemoPayRequest;
import com.college.events.model.Event;
import com.college.events.model.PaymentRecord;
import com.college.events.model.Registration;
import com.college.events.model.UserProfile;
import com.college.events.model.VerifyPaymentRequest;
import com.college.events.repository.EventRepository;
import com.college.events.repository.PaymentRepository;
import com.college.events.repository.RegistrationRepository;
import com.college.events.repository.UserRepository;
import com.college.events.service.NotificationService;
import com.college.events.service.PaymentService;
import com.college.events.service.RegistrationService;
import com.college.events.util.CryptoUtil;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Tests the real PaymentService (in DEMO mode, no Razorpay keys) against in-memory fake
 * repositories - so no database and no internet are needed.
 * It proves the important security rules of the payment flow.
 */
class PaymentFlowTest {

    // ===================================================== fake "database"
    static class FakePayments extends PaymentRepository {
        final List<PaymentRecord> rows = new ArrayList<>();
        FakePayments() { super(null); }

        @Override public void create(String orderId, int userId, String usn, int eventId, String title, BigDecimal amount) {
            rows.add(new PaymentRecord(rows.size() + 1, orderId, null, userId, usn, eventId, title, amount, "PENDING"));
        }
        @Override public Optional<PaymentRecord> findByOrderId(String orderId) {
            return rows.stream().filter(p -> p.orderId().equals(orderId)).findFirst();
        }
        @Override public Optional<PaymentRecord> findByOrderIdForUpdate(String orderId) { return findByOrderId(orderId); }
        @Override public Optional<PaymentRecord> findReusablePending(int userId, int eventId, BigDecimal amount) {
            return rows.stream().filter(p -> p.userId() == userId && p.eventId() == eventId
                    && "PENDING".equals(p.status()) && p.amount().compareTo(amount) == 0).findFirst();
        }
        @Override public boolean hasSuccessfulPayment(int userId, int eventId) {
            return rows.stream().anyMatch(p -> p.userId() == userId && p.eventId() == eventId && "SUCCESS".equals(p.status()));
        }
        @Override public void markSuccess(int id, String paymentId, String signature) {
            PaymentRecord old = rows.get(id - 1);
            // the database UNIQUE key (user_id, event_id, success_flag)
            for (PaymentRecord other : rows) {
                if (other.id() != id && other.userId().equals(old.userId()) && other.eventId().equals(old.eventId())
                        && "SUCCESS".equals(other.status())) {
                    throw new DuplicateKeyException("duplicate successful payment");
                }
            }
            rows.set(id - 1, new PaymentRecord(old.id(), old.orderId(), paymentId, old.userId(), old.usn(),
                    old.eventId(), old.eventTitle(), old.amount(), "SUCCESS"));
        }
        @Override public void markFailed(int id, String reason) {
            PaymentRecord old = rows.get(id - 1);
            if (!"SUCCESS".equals(old.status())) {
                rows.set(id - 1, new PaymentRecord(old.id(), old.orderId(), old.paymentId(), old.userId(), old.usn(),
                        old.eventId(), old.eventTitle(), old.amount(), "FAILED"));
            }
        }
        String statusOf(String orderId) { return findByOrderId(orderId).get().status(); }
    }

    static class FakeEvents extends EventRepository {
        final Event event;
        FakeEvents(Event event) { super(null); this.event = event; }
        @Override public Optional<Event> findById(int id) { return id == event.id() ? Optional.of(event) : Optional.empty(); }
    }

    static class FakeUsers extends UserRepository {
        FakeUsers() { super(null); }
        @Override public Optional<UserProfile> findProfileById(int userId) {
            return Optional.of(new UserProfile(userId, "Student " + userId, "s" + userId + "@atme.com", "STUDENT",
                    "4AD24CS10" + userId, "9876543210", 6, 1, "CSE", "Computer Science & Engineering"));
        }
    }

    static class FakeRegistrations extends RegistrationRepository {
        final List<Registration> rows = new ArrayList<>();
        FakeRegistrations() { super(null); }
        @Override public boolean exists(int userId, int eventId) { return findByUserAndEvent(userId, eventId).isPresent(); }
        @Override public void create(int userId, int eventId, Integer paymentId) {
            if (exists(userId, eventId)) throw new DuplicateKeyException("duplicate registration");
            rows.add(new Registration(rows.size() + 1, userId, eventId, false, paymentId));
        }
        @Override public Optional<Registration> findByUserAndEvent(int userId, int eventId) {
            return rows.stream().filter(r -> r.userId() == userId && r.eventId() == eventId).findFirst();
        }
    }

    // ===================================================== test set-up
    private FakePayments payments;
    private FakeRegistrations registrations;
    private PaymentService service;

    private final AuthUser alice = new AuthUser(1, "Alice", "STUDENT");
    private final AuthUser bob = new AuthUser(2, "Bob", "STUDENT");

    private void setUp(String fee) {
        Event paidEvent = new Event(5, "Code Sprint", "desc", "Technical", LocalDate.now().plusDays(10), "10:00 AM",
                "Lab 1", "CSE", 50, new BigDecimal(fee), LocalDate.now().plusDays(8), "APPROVED", 0);

        payments = new FakePayments();
        registrations = new FakeRegistrations();
        FakeEvents events = new FakeEvents(paidEvent);

        NotificationService silent = new NotificationService(null, null) {
            @Override public void registrationConfirmed(int userId, Event e, int registrationId, boolean paid) { }
        };
        RegistrationService registrationService = new RegistrationService(registrations, silent);

        // runs the code directly instead of opening a real database transaction
        TransactionTemplate directRun = new TransactionTemplate() {
            @Override public <T> T execute(TransactionCallback<T> action) { return action.doInTransaction(null); }
        };

        // empty Razorpay keys  ->  DEMO mode
        service = new PaymentService(payments, events, new FakeUsers(), registrations, registrationService,
                directRun, new ObjectMapper(), "", "", "");
    }

    private String demoSignature(String orderId, String paymentId) {
        return CryptoUtil.hmacSha256Hex("demo-secret-only-used-when-no-razorpay-keys-are-set", orderId + "|" + paymentId);
    }

    // ===================================================== the tests
    @Test
    void successfulDemoPaymentConfirmsTheRegistration() {
        setUp("100.00");
        Map<String, Object> order = service.createOrder(alice, 5);
        String orderId = (String) order.get("orderId");

        assertEquals(10000L, order.get("amount"));                  // Rs. 100 = 10000 paise
        assertEquals(true, order.get("demoMode"));

        Map<String, Object> result = service.demoPay(alice, new DemoPayRequest(orderId, true));

        assertEquals("SUCCESS", result.get("status"));
        assertEquals("SUCCESS", payments.statusOf(orderId));
        assertTrue(registrations.exists(1, 5));                     // registration exists ONLY after verified payment
    }

    @Test
    void registrationDoesNotExistBeforePaymentIsVerified() {
        setUp("100.00");
        service.createOrder(alice, 5);
        assertFalse(registrations.exists(1, 5));
    }

    @Test
    void forgedSignatureIsRejectedAndNobodyGetsRegistered() {
        setUp("100.00");
        String orderId = (String) service.createOrder(alice, 5).get("orderId");

        VerifyPaymentRequest forged = new VerifyPaymentRequest(orderId, "pay_fake123", "00000000deadbeef");
        assertThrows(ApiException.class, () -> service.verify(alice, forged));

        assertEquals("FAILED", payments.statusOf(orderId));
        assertFalse(registrations.exists(1, 5));
    }

    @Test
    void validSignatureForDifferentOrderIsRejected() {
        setUp("100.00");
        String orderId = (String) service.createOrder(alice, 5).get("orderId");
        // signature was made for another payment id
        String sig = demoSignature(orderId, "pay_real_one");
        assertThrows(ApiException.class,
                () -> service.verify(alice, new VerifyPaymentRequest(orderId, "pay_other_one", sig)));
        assertFalse(registrations.exists(1, 5));
    }

    @Test
    void studentCannotVerifySomeoneElsesOrder() {
        setUp("100.00");
        String orderId = (String) service.createOrder(alice, 5).get("orderId");
        String sig = demoSignature(orderId, "pay_1");
        // Bob tries to use Alice's order
        assertThrows(ApiException.class,
                () -> service.verify(bob, new VerifyPaymentRequest(orderId, "pay_1", sig)));
        assertFalse(registrations.exists(2, 5));
        assertFalse(registrations.exists(1, 5));
    }

    @Test
    void verifyingTwiceDoesNotCreateTwoRegistrations() {
        setUp("100.00");
        String orderId = (String) service.createOrder(alice, 5).get("orderId");
        String sig = demoSignature(orderId, "pay_1");
        VerifyPaymentRequest request = new VerifyPaymentRequest(orderId, "pay_1", sig);

        Map<String, Object> first = service.verify(alice, request);
        Map<String, Object> second = service.verify(alice, request);     // e.g. browser retried

        assertEquals("SUCCESS", first.get("status"));
        assertEquals("SUCCESS", second.get("status"));
        assertEquals(1, registrations.rows.size());
    }

    @Test
    void cannotPayAgainAfterSuccessfulPayment() {
        setUp("100.00");
        String orderId = (String) service.createOrder(alice, 5).get("orderId");
        service.demoPay(alice, new DemoPayRequest(orderId, true));

        assertThrows(ApiException.class, () -> service.createOrder(alice, 5));   // already registered
    }

    @Test
    void doubleClickReusesTheSameOrder() {
        setUp("100.00");
        String first = (String) service.createOrder(alice, 5).get("orderId");
        String second = (String) service.createOrder(alice, 5).get("orderId");
        assertEquals(first, second);
        assertEquals(1, payments.rows.size());
    }

    @Test
    void failedPaymentCanBeRetried() {
        setUp("100.00");
        String firstOrder = (String) service.createOrder(alice, 5).get("orderId");
        Map<String, Object> failed = service.demoPay(alice, new DemoPayRequest(firstOrder, false));
        assertEquals("FAILED", failed.get("status"));
        assertEquals("FAILED", payments.statusOf(firstOrder));
        assertFalse(registrations.exists(1, 5));

        String secondOrder = (String) service.createOrder(alice, 5).get("orderId");   // new order
        assertFalse(firstOrder.equals(secondOrder));
        service.demoPay(alice, new DemoPayRequest(secondOrder, true));
        assertTrue(registrations.exists(1, 5));
    }

    @Test
    void freeEventCannotBePaidFor() {
        setUp("0.00");
        assertThrows(ApiException.class, () -> service.createOrder(alice, 5));
    }

    @Test
    void emptyPaymentDetailsAreRejected() {
        setUp("100.00");
        assertThrows(ApiException.class, () -> service.verify(alice, new VerifyPaymentRequest("", "", "")));
        assertThrows(ApiException.class, () -> service.verify(alice, new VerifyPaymentRequest("order_x", null, "sig")));
    }

    @Test
    void duplicateSuccessfulPaymentIsBlockedByTheUniqueKey() {
        setUp("100.00");
        String order1 = (String) service.createOrder(alice, 5).get("orderId");
        service.demoPay(alice, new DemoPayRequest(order1, true));

        // a second order for the same student + event is inserted behind the scenes (e.g. a race condition)
        payments.create("order_race_2", 1, "4AD24CS101", 5, "Code Sprint", new BigDecimal("100.00"));
        String sig = demoSignature("order_race_2", "pay_race");
        assertThrows(ApiException.class,
                () -> service.verify(alice, new VerifyPaymentRequest("order_race_2", "pay_race", sig)));
        assertEquals(1, registrations.rows.size());
    }
}
