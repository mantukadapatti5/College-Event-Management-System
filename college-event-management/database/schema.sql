-- =====================================================================
--  College Event Management System  (Version 2)  -  MySQL Database Script
--  Run this whole file once in MySQL Workbench before starting the app.
--  WARNING: it deletes and recreates all tables (use migration_v1_to_v2.sql
--  instead if you want to keep data from Version 1).
-- =====================================================================

CREATE DATABASE IF NOT EXISTS event_management;
USE event_management;

-- Drop old tables (children first, because of foreign keys)
DROP TABLE IF EXISTS certificates;
DROP TABLE IF EXISTS notifications;
DROP TABLE IF EXISTS registrations;
DROP TABLE IF EXISTS payments;
DROP TABLE IF EXISTS events;
DROP TABLE IF EXISTS students;
DROP TABLE IF EXISTS departments;
DROP TABLE IF EXISTS users;

-- ---------------------------------------------------------------------
--  TABLE 1: departments  (CSE, ISE, ECE ...)
-- ---------------------------------------------------------------------
CREATE TABLE departments (
    id    INT AUTO_INCREMENT PRIMARY KEY,
    code  VARCHAR(10)  NOT NULL UNIQUE,
    name  VARCHAR(100) NOT NULL
);

-- ---------------------------------------------------------------------
--  TABLE 2: users  (login accounts: authentication + role only)
--  role is 'STUDENT' or 'ADMIN'. password is a BCrypt hash.
-- ---------------------------------------------------------------------
CREATE TABLE users (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    email       VARCHAR(100) NOT NULL UNIQUE,
    password    VARCHAR(100) NOT NULL,
    role        VARCHAR(10)  NOT NULL DEFAULT 'STUDENT',
    created_at  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);

-- ---------------------------------------------------------------------
--  TABLE 3: students  (profile of every STUDENT user)
--  user_id is UNIQUE and usn is UNIQUE -> a student can never be duplicated.
-- ---------------------------------------------------------------------
CREATE TABLE students (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    user_id        INT         NOT NULL UNIQUE,
    usn            VARCHAR(20) NOT NULL UNIQUE,
    department_id  INT         NOT NULL,
    semester       TINYINT     NOT NULL DEFAULT 1,
    phone          VARCHAR(15),
    created_at     TIMESTAMP   DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id)       REFERENCES users(id)       ON DELETE CASCADE,
    FOREIGN KEY (department_id) REFERENCES departments(id)
);

-- ---------------------------------------------------------------------
--  TABLE 4: events
--  status: 'PENDING' (hidden), 'APPROVED' (visible) or 'CANCELLED'
--  registration_fee = 0 means a FREE event
-- ---------------------------------------------------------------------
CREATE TABLE events (
    id                    INT AUTO_INCREMENT PRIMARY KEY,
    title                 VARCHAR(150) NOT NULL,
    description           TEXT,
    category              VARCHAR(50),
    event_date            DATE         NOT NULL,
    event_time            VARCHAR(20),
    venue                 VARCHAR(100) NOT NULL,
    organizer             VARCHAR(100),
    max_participants      INT          NOT NULL DEFAULT 100,
    registration_fee      DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    registration_deadline DATE         NULL,
    status                VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    created_at            TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);

-- ---------------------------------------------------------------------
--  TABLE 5: payments  (one row per Razorpay order)
--  status: 'PENDING' -> 'SUCCESS' or 'FAILED'
--  success_flag is set to 1 only for SUCCESS rows. Together with the UNIQUE key
--  below, the DATABASE ITSELF refuses a second successful payment by the same
--  student for the same event (NULLs are allowed many times in a UNIQUE key).
-- ---------------------------------------------------------------------
CREATE TABLE payments (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    order_id        VARCHAR(60)   NOT NULL UNIQUE,
    payment_id      VARCHAR(60)   UNIQUE,
    signature       VARCHAR(200),
    user_id         INT           NOT NULL,
    usn             VARCHAR(20)   NOT NULL,
    event_id        INT,
    event_title     VARCHAR(150)  NOT NULL,
    amount          DECIMAL(10,2) NOT NULL,
    currency        VARCHAR(5)    NOT NULL DEFAULT 'INR',
    status          VARCHAR(10)   NOT NULL DEFAULT 'PENDING',
    failure_reason  VARCHAR(255),
    success_flag    TINYINT       NULL DEFAULT NULL,
    created_at      TIMESTAMP     DEFAULT CURRENT_TIMESTAMP,
    paid_at         DATETIME      NULL,
    UNIQUE KEY uq_one_success_payment (user_id, event_id, success_flag),
    FOREIGN KEY (user_id)  REFERENCES users(id),
    FOREIGN KEY (event_id) REFERENCES events(id) ON DELETE SET NULL
);

-- ---------------------------------------------------------------------
--  TABLE 6: registrations  (which student registered for which event)
--  UNIQUE (user_id, event_id) stops a student registering twice.
--  payment_id is filled for paid events (confirmed only after verified payment).
-- ---------------------------------------------------------------------
CREATE TABLE registrations (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    user_id        INT     NOT NULL,
    event_id       INT     NOT NULL,
    payment_id     INT     NULL,
    registered_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    attended       BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE KEY unique_registration (user_id, event_id),
    FOREIGN KEY (user_id)    REFERENCES users(id)    ON DELETE CASCADE,
    FOREIGN KEY (event_id)   REFERENCES events(id)   ON DELETE CASCADE,
    FOREIGN KEY (payment_id) REFERENCES payments(id) ON DELETE SET NULL
);

-- ---------------------------------------------------------------------
--  TABLE 7: notifications
--  UNIQUE (user_id, dedupe_key) -> the same notification can never be
--  stored twice for the same student (e.g. "NEW_EVENT:5").
-- ---------------------------------------------------------------------
CREATE TABLE notifications (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    user_id     INT          NOT NULL,
    event_id    INT          NULL,
    type        VARCHAR(30)  NOT NULL,
    title       VARCHAR(150) NOT NULL,
    message     VARCHAR(500) NOT NULL,
    is_read     BOOLEAN      NOT NULL DEFAULT FALSE,
    dedupe_key  VARCHAR(100) NOT NULL,
    created_at  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_notification (user_id, dedupe_key),
    INDEX idx_notification_user (user_id, is_read),
    FOREIGN KEY (user_id)  REFERENCES users(id)  ON DELETE CASCADE,
    FOREIGN KEY (event_id) REFERENCES events(id) ON DELETE SET NULL
);

-- ---------------------------------------------------------------------
--  TABLE 8: certificates  (one certificate per attended registration)
-- ---------------------------------------------------------------------
CREATE TABLE certificates (
    id               INT AUTO_INCREMENT PRIMARY KEY,
    registration_id  INT         NOT NULL UNIQUE,
    certificate_no   VARCHAR(30) NOT NULL UNIQUE,
    issued_at        TIMESTAMP   DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (registration_id) REFERENCES registrations(id) ON DELETE CASCADE
);

-- =====================================================================
--  SAMPLE DATA  (so the project looks alive on the first run)
-- =====================================================================

INSERT INTO departments (code, name) VALUES
('CSE',   'Computer Science & Engineering'),
('ISE',   'Information Science & Engineering'),
('ECE',   'Electronics & Communication Engineering'),
('EEE',   'Electrical & Electronics Engineering'),
('MECH',  'Mechanical Engineering'),
('CIVIL', 'Civil Engineering'),
('AIML',  'Artificial Intelligence & Machine Learning'),
('OTHER', 'Other');

-- Demo logins:
--   Admin   ->  admin@atme.com    /  admin123
--   Student ->  student@atme.com  /  student123   (all other students use the same password)
INSERT INTO users (name, email, password, role) VALUES
('Admin',        'admin@atme.com',   '$2a$10$GUpXkDPgl.t70yFOWQ.d9eKmK5/DRcrBpRbQCwxAlXbhALPC992f2', 'ADMIN'),
('Demo Student', 'student@atme.com', '$2a$10$LL65Wu44.xm9ugsCjmoL9uY.0lm9XsStZZBXBmAvwWSTYuUMrOfB6', 'STUDENT'),
('Rahul Sharma', 'rahul@atme.com',   '$2a$10$LL65Wu44.xm9ugsCjmoL9uY.0lm9XsStZZBXBmAvwWSTYuUMrOfB6', 'STUDENT'),
('Priya Nair',   'priya@atme.com',   '$2a$10$LL65Wu44.xm9ugsCjmoL9uY.0lm9XsStZZBXBmAvwWSTYuUMrOfB6', 'STUDENT'),
('Sneha Patil',  'sneha@atme.com',   '$2a$10$LL65Wu44.xm9ugsCjmoL9uY.0lm9XsStZZBXBmAvwWSTYuUMrOfB6', 'STUDENT'),
('Arjun Reddy',  'arjun@atme.com',   '$2a$10$LL65Wu44.xm9ugsCjmoL9uY.0lm9XsStZZBXBmAvwWSTYuUMrOfB6', 'STUDENT'),
('Kavya Rao',    'kavya@atme.com',   '$2a$10$LL65Wu44.xm9ugsCjmoL9uY.0lm9XsStZZBXBmAvwWSTYuUMrOfB6', 'STUDENT'),
('Imran Khan',   'imran@atme.com',   '$2a$10$LL65Wu44.xm9ugsCjmoL9uY.0lm9XsStZZBXBmAvwWSTYuUMrOfB6', 'STUDENT');

-- users 2..8 are students; department_id: 1=CSE 2=ISE 3=ECE 4=EEE 5=MECH 6=CIVIL
INSERT INTO students (user_id, usn, department_id, semester, phone) VALUES
(2, '4AD24CS100', 1, 6, '9876500001'),
(3, '4AD24CS101', 1, 6, '9876500002'),
(4, '4AD24EC102', 3, 4, '9876500003'),
(5, '4AD24ME103', 5, 2, '9876500004'),
(6, '4AD24IS104', 2, 6, '9876500005'),
(7, '4AD24EE105', 4, 4, '9876500006'),
(8, '4AD24CV106', 6, 8, '9876500007');

-- Dates are relative to today, so the "upcoming" events are always upcoming.
INSERT INTO events (title, description, category, event_date, event_time, venue, organizer,
                    max_participants, registration_fee, registration_deadline, status) VALUES
('Code Sprint 2026',
 'A 3-hour competitive programming contest for all branches. Solve problems in C, C++, Java or Python. Winners get cash prizes and certificates.',
 'Technical', DATE_ADD(CURDATE(), INTERVAL 10 DAY), '10:00 AM', 'Computer Lab 1', 'CSE Department',
 60, 100.00, DATE_ADD(CURDATE(), INTERVAL 8 DAY), 'APPROVED'),

('AI and Machine Learning Workshop',
 'Hands-on one-day workshop on the basics of machine learning using Python. Bring your laptop. No prior experience needed.',
 'Workshop', DATE_ADD(CURDATE(), INTERVAL 15 DAY), '09:30 AM', 'Seminar Hall A', 'Coding Club',
 40, 250.00, DATE_ADD(CURDATE(), INTERVAL 13 DAY), 'APPROVED'),

('Cultural Night - Rangotsav',
 'An evening of music, dance, drama and fun. Open for all students. Come and show your talent on stage!',
 'Cultural', DATE_ADD(CURDATE(), INTERVAL 25 DAY), '05:00 PM', 'Open Air Theatre', 'Student Cultural Committee',
 200, 0.00, DATE_ADD(CURDATE(), INTERVAL 23 DAY), 'APPROVED'),

('Inter-College Football Tournament',
 'Knockout football tournament between 8 colleges. Register your team members individually here.',
 'Sports', DATE_ADD(CURDATE(), INTERVAL 30 DAY), '08:00 AM', 'College Ground', 'Sports Department',
 80, 0.00, DATE_ADD(CURDATE(), INTERVAL 28 DAY), 'APPROVED'),

('Career Guidance Seminar',
 'Talk by industry experts about placements, higher studies and interview preparation for final year students.',
 'Seminar', DATE_ADD(CURDATE(), INTERVAL 7 DAY), '11:00 AM', 'Auditorium', 'Training and Placement Cell',
 150, 0.00, DATE_ADD(CURDATE(), INTERVAL 5 DAY), 'APPROVED'),

('Robotics Expo',
 'Display and demo of student robotics projects. This event is waiting for admin approval.',
 'Technical', DATE_ADD(CURDATE(), INTERVAL 40 DAY), '10:00 AM', 'Mechanical Block', 'Robotics Club',
 50, 150.00, DATE_ADD(CURDATE(), INTERVAL 38 DAY), 'PENDING'),

-- A past (paid) event, so you can see attendance, payments and certificates working
('Web Development Bootcamp',
 'Two-hour introduction to HTML, CSS and JavaScript. This event is already completed.',
 'Workshop', DATE_SUB(CURDATE(), INTERVAL 10 DAY), '02:00 PM', 'Computer Lab 2', 'Coding Club',
 50, 50.00, DATE_SUB(CURDATE(), INTERVAL 12 DAY), 'APPROVED');

-- Sample payments (demo data). Event 7 = the past paid event.
INSERT INTO payments (order_id, payment_id, signature, user_id, usn, event_id, event_title,
                      amount, status, failure_reason, success_flag, paid_at) VALUES
('order_demo_seed001', 'pay_demo_seed001', 'seed', 2, '4AD24CS100', 7, 'Web Development Bootcamp', 50.00, 'SUCCESS', NULL, 1, DATE_SUB(NOW(), INTERVAL 12 DAY)),
('order_demo_seed002', 'pay_demo_seed002', 'seed', 3, '4AD24CS101', 7, 'Web Development Bootcamp', 50.00, 'SUCCESS', NULL, 1, DATE_SUB(NOW(), INTERVAL 12 DAY)),
('order_demo_seed003', 'pay_demo_seed003', 'seed', 4, '4AD24EC102', 7, 'Web Development Bootcamp', 50.00, 'SUCCESS', NULL, 1, DATE_SUB(NOW(), INTERVAL 11 DAY)),
('order_demo_seed004', NULL, NULL, 5, '4AD24ME103', 1, 'Code Sprint 2026', 100.00, 'PENDING', NULL, NULL, NULL),
('order_demo_seed005', NULL, NULL, 3, '4AD24CS101', 2, 'AI and Machine Learning Workshop', 250.00, 'FAILED', 'Payment declined by bank', NULL, NULL);

-- Sample registrations (event 7 is the past one: demo student and Rahul attended)
INSERT INTO registrations (user_id, event_id, payment_id, attended) VALUES
(2, 7, 1,    TRUE),
(3, 7, 2,    TRUE),
(4, 7, 3,    FALSE),
(2, 3, NULL, FALSE),
(3, 3, NULL, FALSE),
(6, 3, NULL, FALSE),
(4, 4, NULL, FALSE),
(7, 4, NULL, FALSE),
(2, 5, NULL, FALSE);

-- Sample notifications: every student gets a "new event" notice for each upcoming approved event
INSERT INTO notifications (user_id, event_id, type, title, message, dedupe_key)
SELECT u.id, e.id, 'NEW_EVENT',
       CONCAT('New event: ', e.title),
       CONCAT(e.title, ' is now open for registration at ', e.venue, ' on ', DATE_FORMAT(e.event_date, '%d %b %Y'), '.'),
       CONCAT('NEW_EVENT:', e.id)
FROM users u CROSS JOIN events e
WHERE u.role = 'STUDENT' AND e.status = 'APPROVED' AND e.id <> 7;
