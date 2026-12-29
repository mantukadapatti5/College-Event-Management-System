package com.college.events.repository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.college.events.model.PaymentInfo;
import com.college.events.model.PaymentRecord;

/** All SQL queries related to the "payments" table. */
@Repository
public class PaymentRepository {

    private static final String SELECT_RECORD =
            "SELECT id, order_id, payment_id, user_id, usn, event_id, event_title, amount, status FROM payments ";

    private static final String SELECT_INFO =
            "SELECT p.id, p.order_id, p.payment_id, u.name AS student_name, p.usn, p.event_id, p.event_title, "
            + "p.amount, p.currency, p.status, p.failure_reason, "
            + "DATE_FORMAT(p.created_at, '%d %b %Y, %h:%i %p') AS created_at, "
            + "DATE_FORMAT(p.paid_at, '%d %b %Y, %h:%i %p') AS paid_at "
            + "FROM payments p JOIN users u ON p.user_id = u.id ";

    private final JdbcTemplate jdbc;
    private final RowMapper<PaymentRecord> recordMapper = new DataClassRowMapper<>(PaymentRecord.class);
    private final RowMapper<PaymentInfo> infoMapper = new DataClassRowMapper<>(PaymentInfo.class);

    public PaymentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // A new order starts as PENDING
    public void create(String orderId, int userId, String usn, int eventId, String eventTitle, BigDecimal amount) {
        jdbc.update("INSERT INTO payments (order_id, user_id, usn, event_id, event_title, amount, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'PENDING')",
                orderId, userId, usn, eventId, eventTitle, amount);
    }

    public Optional<PaymentRecord> findByOrderId(String orderId) {
        List<PaymentRecord> list = jdbc.query(SELECT_RECORD + "WHERE order_id = ?", recordMapper, orderId);
        return list.stream().findFirst();
    }

    // Locks the row until the transaction ends, so two requests can not complete the same payment twice
    public Optional<PaymentRecord> findByOrderIdForUpdate(String orderId) {
        List<PaymentRecord> list = jdbc.query(SELECT_RECORD + "WHERE order_id = ? FOR UPDATE", recordMapper, orderId);
        return list.stream().findFirst();
    }

    // An unpaid order created in the last 30 minutes for the same student + event + amount can be reused
    public Optional<PaymentRecord> findReusablePending(int userId, int eventId, BigDecimal amount) {
        List<PaymentRecord> list = jdbc.query(SELECT_RECORD
                        + "WHERE user_id = ? AND event_id = ? AND status = 'PENDING' AND amount = ? "
                        + "AND created_at > DATE_SUB(NOW(), INTERVAL 30 MINUTE) ORDER BY id DESC LIMIT 1",
                recordMapper, userId, eventId, amount);
        return list.stream().findFirst();
    }

    public boolean hasSuccessfulPayment(int userId, int eventId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE user_id = ? AND event_id = ? AND status = 'SUCCESS'",
                Integer.class, userId, eventId);
        return count != null && count > 0;
    }

    // success_flag = 1 activates the UNIQUE key (one successful payment per student per event)
    public void markSuccess(int id, String paymentId, String signature) {
        jdbc.update("UPDATE payments SET payment_id = ?, signature = ?, status = 'SUCCESS', success_flag = 1, "
                + "paid_at = NOW(), failure_reason = NULL WHERE id = ?", paymentId, signature, id);
    }

    // A SUCCESS payment is never changed back to FAILED
    public void markFailed(int id, String reason) {
        jdbc.update("UPDATE payments SET status = 'FAILED', failure_reason = ? WHERE id = ? AND status <> 'SUCCESS'",
                reason, id);
    }

    public List<PaymentInfo> findByUser(int userId) {
        return jdbc.query(SELECT_INFO + "WHERE p.user_id = ? ORDER BY p.id DESC", infoMapper, userId);
    }

    // Admin view with optional filters (status and/or event)
    public List<PaymentInfo> findAllForAdmin(String status, Integer eventId) {
        StringBuilder sql = new StringBuilder(SELECT_INFO + "WHERE 1 = 1 ");
        List<Object> params = new ArrayList<>();
        if (status != null) {
            sql.append("AND p.status = ? ");
            params.add(status);
        }
        if (eventId != null) {
            sql.append("AND p.event_id = ? ");
            params.add(eventId);
        }
        sql.append("ORDER BY p.id DESC LIMIT 500");
        return jdbc.query(sql.toString(), infoMapper, params.toArray());
    }

    // Totals for the admin payments tab
    public Map<String, Object> summary() {
        return jdbc.queryForMap("SELECT "
                + "COALESCE(SUM(CASE WHEN status = 'SUCCESS' THEN amount END), 0) AS total_collected, "
                + "COUNT(CASE WHEN status = 'SUCCESS' THEN 1 END) AS success_count, "
                + "COUNT(CASE WHEN status = 'PENDING' THEN 1 END) AS pending_count, "
                + "COUNT(CASE WHEN status = 'FAILED' THEN 1 END) AS failed_count "
                + "FROM payments");
    }
}
