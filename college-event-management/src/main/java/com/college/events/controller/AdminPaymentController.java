package com.college.events.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.college.events.exception.ApiException;
import com.college.events.model.PaymentInfo;
import com.college.events.repository.PaymentRepository;
import com.college.events.util.AuthUtil;

import jakarta.servlet.http.HttpServletRequest;

/** Admin: view and monitor all event payments. */
@RestController
@RequestMapping("/api/admin/payments")
public class AdminPaymentController {

    private static final Set<String> STATUSES = Set.of("SUCCESS", "PENDING", "FAILED");

    private final PaymentRepository paymentRepo;

    public AdminPaymentController(PaymentRepository paymentRepo) {
        this.paymentRepo = paymentRepo;
    }

    // GET /api/admin/payments?status=SUCCESS&eventId=3   (both optional)
    @GetMapping
    public List<PaymentInfo> payments(@RequestParam(value = "status", required = false) String status,
                                      @RequestParam(value = "eventId", required = false) Integer eventId,
                                      HttpServletRequest request) {
        AuthUtil.requireAdmin(request);

        String cleanStatus = null;
        if (status != null && !status.trim().isEmpty()) {
            cleanStatus = status.trim().toUpperCase();
            if (!STATUSES.contains(cleanStatus)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Status must be SUCCESS, PENDING or FAILED");
            }
        }
        return paymentRepo.findAllForAdmin(cleanStatus, eventId);
    }

    // GET /api/admin/payments/summary  -> totals for the cards at the top
    @GetMapping("/summary")
    public Map<String, Object> summary(HttpServletRequest request) {
        AuthUtil.requireAdmin(request);
        Map<String, Object> raw = paymentRepo.summary();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalCollected", raw.get("total_collected"));
        result.put("successCount", raw.get("success_count"));
        result.put("pendingCount", raw.get("pending_count"));
        result.put("failedCount", raw.get("failed_count"));
        return result;
    }
}
