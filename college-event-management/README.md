# 🎓 College Event Management System  (Version 2)

**Mini Project (BCS586) – VTU | ATME College of Engineering, Mysore**

A web application where students discover and register for college events (free or paid), and the admin manages events, students, attendance, payments and certificates.

> Upgrading from Version 1? Read **CHANGES.md** (what changed, database migration, configuration).

---

## 1. What the project does

**Students** – sign up (with department and semester), log in, see events (search, category and free/paid filters), register for free events with one click, **pay online** for paid events, see a **dashboard** (overview, notifications, payment history, profile), receive **real-time notifications** (🔔 bell with unread count), cancel free registrations, and **download certificates as PDF**.

**Admin** – dashboard numbers; create / edit / delete / approve / **cancel** events (with fee and registration deadline); participants and attendance; CSV download; **student search** (name or USN, with live suggestions); **students by department** (counts, department and semester filters); **payment monitoring**.

**Event life cycle:** `Create → Approve (students notified) → Register / Pay → Attend → Certificate`

---

## 2. Technologies

| Part | Technology |
|------|-----------|
| Frontend | HTML, CSS, JavaScript (no frameworks), responsive |
| Backend | **Java 17**, Spring Boot 3.2 (REST API) |
| Database | **MySQL 8** (plain SQL through `JdbcTemplate`) |
| Login | **JWT** (jjwt) in a secure HttpOnly cookie, BCrypt password hashing |
| Payments | **Razorpay** (with automatic Demo Mode when no keys are set) |
| Certificate PDF | OpenPDF |
| Real-time | Server-Sent Events (SSE) |
| Build | Maven |

---

## 3. Install first

| Software | Version | Notes |
|----------|---------|-------|
| JDK | 17 or newer | `java -version` |
| MySQL Server + Workbench | 8.x | remember the root password |
| An IDE | IntelliJ IDEA Community (easiest), Eclipse or VS Code | Maven is built into IntelliJ/Eclipse |
| Maven | only for command line / VS Code | `mvn -version` |

Internet is needed the **first time** (Maven downloads libraries).

---

## 4. How to run

### Docker (recommended for a fresh local setup)

Install and start Docker Desktop, then from the project folder run:

```powershell
Copy-Item .env.example .env
# Edit .env and replace both values with long, random secrets.
docker compose up --build -d
docker compose logs -f app
```

Open **http://localhost:8080** after the app starts. Docker Compose starts a private MySQL 8 container, initializes its fresh database from `database/schema.sql`, and runs the app in demo payment mode. The database is stored in the `mysql_data` Docker volume and is not exposed on a host port. Keep `.env` private; it is excluded from Git and Docker build context. Stop the stack with `docker compose down`; this keeps database data. **Do not** run `docker compose down -v` unless you intend to permanently delete that database.

The schema script drops and recreates tables, but the MySQL image runs it only when initializing an empty data volume. For an existing installation or database, follow the database migration instructions instead of deleting its volume.

### Step 1 – Database
MySQL Workbench → **File → Open SQL Script…** → `database/schema.sql` → click ⚡ **Execute**.
You should see database `event_management` with **8 tables**: `departments, users, students, events, payments, registrations, notifications, certificates`.

> ⚠️ `schema.sql` **deletes and recreates** everything. To keep Version 1 data use `database/migration_v1_to_v2.sql` instead (see CHANGES.md).

### Step 2 – Configuration
Open `src/main/resources/application.properties` and set:

```properties
spring.datasource.password=YOUR_MYSQL_PASSWORD
app.jwt.secret=ANY-LONG-RANDOM-TEXT-AT-LEAST-32-CHARACTERS
```
Leave the two `razorpay.*` keys empty to use **Demo Payment Mode** (see section 6).

### Step 3 – Start
- **IntelliJ:** File → Open → project folder (with `pom.xml`) → wait for Maven → open `EventManagementApplication.java` → ▶ Run.
- **VS Code:** install *Extension Pack for Java* → open folder → Run above `main`.
- **Eclipse:** Import → Existing Maven Projects → Run As → Java Application.
- **Command line:** `mvn spring-boot:run`  (stop with `Ctrl + C`).

Wait for: `=== College Event Management System started ===`

### Step 4 – Open **http://localhost:8080**
(Never double-click the HTML files.)

---

## 5. Demo accounts

| Role | Email | Password |
|------|-------|----------|
| **Admin** | admin@atme.com | admin123 |
| **Student** | student@atme.com | student123 |
| Students | rahul@ / priya@ / sneha@ / arjun@ / kavya@ / imran@ `atme.com` | student123 |

New sign-ups need a password of **8+ characters with a letter and a number**.

---

## 6. Payments (Razorpay)

**Demo mode (default, no setup).** If `razorpay.key-id` / `razorpay.key-secret` are empty, clicking *Pay & Register* opens a fake payment screen (marked **DEMO PAYMENT MODE**) with "Pay" and "Simulate failure" buttons. No real money is used. The server still runs the **same signature verification** as the real flow.

**Real Razorpay (test mode).**
1. Create a free account at https://dashboard.razorpay.com → switch to **Test Mode** → Settings → **API Keys** → Generate.
2. Put the keys in `application.properties` (or environment variables):
   ```properties
   razorpay.key-id=rzp_test_xxxxxxxx
   razorpay.key-secret=xxxxxxxxxxxxxxxx
   ```
3. Restart. Pay with Razorpay's test cards/UPI (see their "Test Cards" page).
4. *(Optional)* Webhook for the case "student paid but closed the browser": Settings → Webhooks → URL `https://<your-public-url>/api/payments/webhook` (use ngrok for localhost), events `payment.captured`, `payment.failed`, `order.paid`, and put the secret in `razorpay.webhook-secret`.

**Razorpay Live Mode.**
1. Complete the Razorpay account activation and KYC, enable Live Mode, and configure the settlement bank account that will receive funds.
2. Generate live API keys at Razorpay Dashboard → Settings → API Keys. Live keys start with `rzp_live_`.
3. Stop the currently running application, then run:
   ```powershell
   .\start-with-razorpay.ps1
   ```
   Enter the live key ID and key secret at the secure prompts. The secret is supplied only to this running process and is not written to source files.
4. Before accepting public payments, test with a small real payment and a live withdrawal/payout in Razorpay. Configure the webhook URL with a public HTTPS address for production.

**How it stays secure:** the amount always comes from the database; after paying, the browser only sends `order_id, payment_id, signature`; the **server recalculates HMAC-SHA256(order_id|payment_id)** with the secret key and only then marks the payment `SUCCESS` and confirms the registration. A unique database key blocks a second successful payment for the same student and event.

---

## 7. Certificate

- Shown on screen (`Download PDF` / `Print`) and downloadable as **PDF** after the admin marks the student *Present*.
- Contains: college logo, student name, USN, department (from the student's profile), semester, event name, date, venue, **Principal's signature only**, certificate number.
- **Replace the placeholder signature:** put the real scanned signature (transparent PNG) at `src/main/resources/static/images/principal-signature.png`. Logo: `.../images/college-logo.png`.
- Principal's name / college name: `college.principal-name`, `college.name`, `college.location` in `application.properties` (the on-screen preview text is `COLLEGE_LINE` at the top of `static/js/certificate.js`).
- Limitation: the PDF uses standard fonts, so characters outside Western alphabets (e.g. Kannada) appear as `?`.

---

## 8. Notifications

| When | Who gets it |
|------|-------------|
| Admin **approves/publishes** an event | every student |
| Admin **edits** date/time/venue/title | students registered for that event |
| Admin **cancels or deletes** an upcoming event | students registered for that event |
| Registration confirmed (free or verified payment) | that student |
| Event is **tomorrow / today** (hourly job) | registered students |
| **Registration deadline** is today/tomorrow (hourly job) | students not yet registered |

Stored in the `notifications` table. `UNIQUE (user_id, dedupe_key)` makes duplicates impossible. The bell updates instantly through SSE (plus a 60-second fallback check).

---

## 9. Security summary

- BCrypt password hashing; password rules; email/USN/phone validation (browser **and** server).
- JWT in an **HttpOnly, SameSite=Strict** cookie (JavaScript cannot read it); logout cancels the token on the server.
- `AuthFilter` protects admin/student **pages and APIs**; controllers check the role again.
- Every student query uses the user id **from the token**, so students only see their own profile, registrations, payments, certificates and notifications.
- CSRF header check, 5-wrong-passwords lockout (15 min), same error for wrong email/password, security headers, SQL via `?` parameters only, HTML escaping in the browser.

---

## 10. Project structure

```
database/        schema.sql  (fresh install)   migration_v1_to_v2.sql  (keep old data)
src/main/java/com/college/events/
   controller/   Auth, Event, Registration, Notification, Payment, Profile, Department,
                 AdminEvent, AdminStudent, AdminPayment
   service/      Jwt, LoginAttempt, Notification(+Stream), Registration, Payment,
                 CertificatePdf, ReminderScheduler
   repository/   all SQL (User, Department, Event, Registration, Payment, Notification, Certificate)
   config/       AuthFilter, AppConfig
   model/ exception/ util/
src/main/resources/
   application.properties
   static/       HTML pages, css/style.css, js/*.js, images/ (logo, signature)
src/test/java/   CryptoUtilTest, LoginAttemptServiceTest, RegistrationRulesTest, PaymentFlowTest
```

Run the unit tests with `mvn test`.

---

## 11. Common problems

| Problem | Fix |
|---------|-----|
| `Access denied for user 'root'` | wrong password in `application.properties` |
| `Communications link failure` | MySQL not running (Windows: Services → MySQL80 → Start) |
| `Unknown database` / `Table doesn't exist` | run `database/schema.sql` |
| `Unknown column 'semester'` / `'department_id'` | you have the old database: run `schema.sql` or the migration script |
| `app.jwt.secret must be at least 32 characters` | make the secret longer |
| Port 8080 busy | set `server.port=8081` |
| `release version 17 not supported` | install JDK 17+ |
| "Please login first" after a long idle time | token expired (2 hours) – log in again |
| Locked: "Too many failed attempts" | wait 15 minutes (or restart the app) |
| Real Razorpay: "Payment gateway error" | check the keys are **test** keys and internet works |
| Certificate PDF shows `?` in a name | non-Western characters are not supported by the PDF fonts |

---

## 12. Viva questions (short answers)

**Why JWT in a cookie, not localStorage?** An HttpOnly cookie cannot be stolen by injected JavaScript (XSS).
**Why verify the payment on the server?** The browser can be faked. Only the server knows the secret key, so only it can check the signature.
**How are duplicate notifications avoided?** A UNIQUE key on (user, dedupe_key) with `INSERT IGNORE`.
**How are duplicate payments avoided?** The code checks first; a UNIQUE key on (user, event, success_flag) is the final guard.
**How does real-time work?** Server-Sent Events: one open connection per student; the server pushes a message when a notification is stored.
**What is `@Transactional` / TransactionTemplate used for?** Sign-up (users + students) and payment success (payment + registration) must both succeed or both fail.
**How is the department on the certificate found?** `registration → user → students → departments` join, so it always matches the student's profile.

---
*Made by: Aameena Shaikh, Afreen Baig, Ameena Nuha, Faiza Afzal – Guide: Dr. Jayanth Kumar A Rathod*
