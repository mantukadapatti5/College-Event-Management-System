package com.college.events.model;

import java.time.LocalDate;

/** Everything printed on a participation certificate. */
public record CertificateInfo(String certificateNo, String studentName, String usn,
                              String department, Integer semester, String eventTitle,
                              LocalDate eventDate, String venue, String organizer,
                              String issuedOn) {
}
