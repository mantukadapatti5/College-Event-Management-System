package com.college.events.controller;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.college.events.exception.ApiException;
import com.college.events.model.AuthUser;
import com.college.events.model.CertificateInfo;
import com.college.events.model.Event;
import com.college.events.model.Registration;
import com.college.events.model.RegistrationInfo;
import com.college.events.repository.CertificateRepository;
import com.college.events.repository.EventRepository;
import com.college.events.repository.RegistrationRepository;
import com.college.events.service.CertificatePdfService;
import com.college.events.service.RegistrationService;
import com.college.events.util.AuthUtil;

import jakarta.servlet.http.HttpServletRequest;

/** Student actions: register for a FREE event, my registrations, cancel, certificate (view + PDF). */
@RestController
@RequestMapping("/api/registrations")
public class RegistrationController {

    private final RegistrationRepository regRepo;
    private final EventRepository eventRepo;
    private final CertificateRepository certificateRepo;
    private final RegistrationService registrationService;
    private final CertificatePdfService pdfService;

    public RegistrationController(RegistrationRepository regRepo, EventRepository eventRepo,
                                  CertificateRepository certificateRepo,
                                  RegistrationService registrationService, CertificatePdfService pdfService) {
        this.regRepo = regRepo;
        this.eventRepo = eventRepo;
        this.certificateRepo = certificateRepo;
        this.registrationService = registrationService;
        this.pdfService = pdfService;
    }

    // POST /api/registrations/event/5  -> the logged-in student registers for FREE event 5
    @PostMapping("/event/{eventId}")
    public Map<String, String> register(@PathVariable("eventId") int eventId, HttpServletRequest request) {
        AuthUser user = AuthUtil.requireStudent(request);

        Event event = eventRepo.findById(eventId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Event not found"));

        registrationService.ensureEligible(user.id(), event);

        // Paid events can only be registered through the verified payment flow
        if (registrationService.isPaid(event)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "This is a paid event. Please use \"Pay and Register\" to complete the payment.");
        }

        registrationService.register(user.id(), event, null);
        return Map.of("message", "Registered successfully for " + event.title() + "!");
    }

    // GET /api/registrations/my  -> all registrations of the logged-in student (and only his own)
    @GetMapping("/my")
    public List<RegistrationInfo> myRegistrations(HttpServletRequest request) {
        AuthUser user = AuthUtil.requireStudent(request);
        return regRepo.findByUser(user.id());
    }

    // DELETE /api/registrations/12  -> cancel my registration (free events only)
    @DeleteMapping("/{id}")
    public Map<String, String> cancel(@PathVariable("id") int id, HttpServletRequest request) {
        AuthUser user = AuthUtil.requireStudent(request);

        Registration reg = regRepo.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Registration not found"));

        if (!reg.userId().equals(user.id())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You can cancel only your own registration");
        }
        if (reg.paymentId() != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Paid registrations cannot be cancelled online. Please contact the admin about a refund.");
        }
        if (Boolean.TRUE.equals(reg.attended())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Attendance is already marked. Cannot cancel");
        }

        Event event = eventRepo.findById(reg.eventId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Event not found"));
        if (event.eventDate().isBefore(LocalDate.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "This event is over. Cannot cancel");
        }

        regRepo.delete(id);
        return Map.of("message", "Registration cancelled");
    }

    // GET /api/registrations/12/certificate  -> data for the on-screen certificate
    @GetMapping("/{id}/certificate")
    public CertificateInfo certificate(@PathVariable("id") int id, HttpServletRequest request) {
        return loadCertificate(id, request);
    }

    // GET /api/registrations/12/certificate/pdf  -> downloads the certificate as a PDF file
    @GetMapping("/{id}/certificate/pdf")
    public ResponseEntity<byte[]> certificatePdf(@PathVariable("id") int id, HttpServletRequest request) {
        CertificateInfo info = loadCertificate(id, request);
        byte[] pdf = pdfService.generate(info);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + info.certificateNo() + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    // Shared checks: the certificate belongs to the caller (or the caller is admin) and attendance is marked
    private CertificateInfo loadCertificate(int id, HttpServletRequest request) {
        AuthUser user = AuthUtil.requireLogin(request);

        Registration reg = regRepo.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Registration not found"));

        boolean isOwner = reg.userId().equals(user.id());
        boolean isAdmin = "ADMIN".equals(user.role());
        if (!isOwner && !isAdmin) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This certificate does not belong to you");
        }
        if (!Boolean.TRUE.equals(reg.attended())) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Certificate is available only after your attendance is marked");
        }

        // first time: create the certificate record (certificate number is based on the registration id)
        certificateRepo.ensureCertificate(id, String.format("CERT-%d-%06d", LocalDate.now().getYear(), id));
        return certificateRepo.findInfo(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Certificate not found"));
    }
}
