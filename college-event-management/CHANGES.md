# What changed in Version 2

## 1. Student search (admin)
- **Files:** `AdminStudentController`, `UserRepository.searchStudents/suggestStudents`, `admin.html`, `admin.js` (Students tab).
- Search by **name or USN** (LIKE, parameterised). Typing waits 300 ms, then shows up to 8 **suggestions** and updates the table.
- Table shows Name, USN, Department, Semester, Email (+ phone, events).
- Validation: only letters, digits, space, `. ' -` (max 50) – checked in the browser and on the server (400 error otherwise). Empty result shows **"No student found"**.

## 2. Department-wise students
- New tables `departments` and `students` (usn and user_id UNIQUE → no duplicate students).
- `GET /api/admin/departments/summary` → cards with the student count per department (departments with 0 students included).
- Click a card / use the department and semester drop-downs to filter. All values come from the database.

## 3. Certificate
- `CertificatePdfService` builds an **A4 landscape PDF** with OpenPDF: logo, name, USN, department, semester, event, date, venue, organizer, **Principal signature only**, certificate number. Long names/titles shrink automatically.
- `GET /api/registrations/{id}/certificate/pdf` (download) and `/certificate` (data for the on-screen preview). Only the owner (or admin) and only after attendance.
- New table `certificates` (one per registration, number `CERT-<year>-<id>`).
- Assets: `static/images/college-logo.png` (from the synopsis), `principal-signature.png` (**placeholder – replace it**).

## 4. Notifications
- Table `notifications` with `UNIQUE(user_id, dedupe_key)` + `INSERT IGNORE` = no duplicates.
- Triggers: publish, update, cancel/delete, registration confirmed, hourly reminders (event tomorrow/today, deadline closing). See README section 8.
- UI: 🔔 bell with unread badge (always visible, also on phones), dropdown, "mark as read / mark all as read", full list in the student dashboard.
- Real-time: SSE `GET /api/notifications/stream`; 60 s polling as fallback.
- New event status `CANCELLED`; new event columns `registration_fee`, `registration_deadline`.

## 5. Authentication and authorization
- `JwtService` (HS256, 120 min, revocation on logout), cookie `EVENT_TOKEN` (HttpOnly, SameSite=Strict, Secure when `app.jwt.cookie-secure=true`).
- `AuthFilter`: protects `admin.html`, `dashboard.html`, `my-registrations.html`, `certificate.html` and `/api/admin|registrations|notifications|payments|profile`; adds CSRF header check and security headers.
- `LoginAttemptService`: lock after 5 wrong passwords for 15 minutes.
- Sign-up validation: name, USN pattern, email, phone, password (8+, letter + number), department, semester.
- `ProfileController`: users read/change **only their own** profile (id comes from the token).
- Removed: `HttpSession` login (replaced by JWT).

## 6. Payments
- `PaymentService`, `PaymentController`, `PaymentRepository`, table `payments` (order id, payment id, signature, USN, event id, amount, status, failure reason).
- Statuses **PENDING / SUCCESS / FAILED**. Registration is created **only after server-side signature verification**, in one DB transaction.
- Duplicates prevented: eligibility check, reuse of an open order, `UNIQUE(user_id,event_id,success_flag)`, `UNIQUE(user_id,event_id)` on registrations, row lock `FOR UPDATE`, idempotent verify.
- Optional webhook `POST /api/payments/webhook` (HMAC-verified).
- Student payment history (dashboard) and admin Payments tab (totals + filters).
- Paid registrations cannot be cancelled online (no refund flow) – the student is told to contact the admin.

## 7. Database
Fresh install: `database/schema.sql`. Keep old data: `database/migration_v1_to_v2.sql` (moves USN/department into `students`, adds columns and tables; old passwords keep working; semester defaults to 1 – students can correct it in their profile).

## 8. Front end
Responsive layout (hamburger menu, scrollable tabs/tables), loading bar, button spinners, toast messages, new pages `dashboard.html`, updated `index/event/register/my-registrations/certificate/admin`.

## Configuration checklist
| Item | Where | Needed? |
|------|-------|---------|
| MySQL password | `spring.datasource.password` or env `SPRING_DATASOURCE_PASSWORD` | yes |
| JWT secret (32+ chars) | `app.jwt.secret` or env `APP_JWT_SECRET` | yes (change it) |
| HTTPS cookie | `app.jwt.cookie-secure=true` / `APP_JWT_COOKIE_SECURE` | when deployed on HTTPS |
| Razorpay keys | `razorpay.key-id`, `razorpay.key-secret` / `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET` | only for real payments (empty = demo mode) |
| Razorpay webhook secret | `razorpay.webhook-secret` / `RAZORPAY_WEBHOOK_SECRET` | optional |
| Principal name / college | `college.*` | optional |
| Principal signature image | `static/images/principal-signature.png` | **replace placeholder** |
| New Maven libraries | jjwt 0.12.5, openpdf 1.3.30, spring-boot-starter-test | downloaded automatically |

## How it was tested (and what was not)
- **Unit tests (29, `mvn test`):** HMAC against a published test vector, forged/tampered/foreign/duplicate payments, retry after failure, login lockout, registration rules.
- **Browser tests (103 checks):** every page, forms and validation, payment flow, notifications in real time between two logged-in browsers, certificate content, route protection, admin search/filters/payments, phone layout – run against a stand-in backend with the same JSON shapes.
- **Not run in my environment:** the real MySQL queries, the Spring wiring, the real OpenPDF output and the live Razorpay API. Run through the demo script once after setup and report any error message.
