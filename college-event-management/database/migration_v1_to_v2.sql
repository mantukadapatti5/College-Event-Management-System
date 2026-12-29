-- =====================================================================
--  MIGRATION  Version 1  ->  Version 2   (keeps your existing data)
--
--  Use this ONLY if you already ran the old schema.sql and want to KEEP
--  your students, events and registrations.
--  If you do not care about the old data, simply run the new schema.sql.
--
--  Run this whole file ONCE in MySQL Workbench.
--  Take a backup first:  Server -> Data Export  (recommended).
-- =====================================================================

USE event_management;

-- ---------------------------------------------------------------- 1. departments
CREATE TABLE departments (
    id    INT AUTO_INCREMENT PRIMARY KEY,
    code  VARCHAR(10)  NOT NULL UNIQUE,
    name  VARCHAR(100) NOT NULL
);

INSERT INTO departments (code, name) VALUES
('CSE',   'Computer Science & Engineering'),
('ISE',   'Information Science & Engineering'),
('ECE',   'Electronics & Communication Engineering'),
('EEE',   'Electrical & Electronics Engineering'),
('MECH',  'Mechanical Engineering'),
('CIVIL', 'Civil Engineering'),
('AIML',  'Artificial Intelligence & Machine Learning'),
('OTHER', 'Other');

-- ---------------------------------------------------------------- 2. students (profile table)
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

-- Move USN + department from the old users table into students.
-- The old free-text department is mapped to a department code. Semester is not known
-- in Version 1, so it is set to 1 (students can correct it from their Profile page).
INSERT INTO students (user_id, usn, department_id, semester)
SELECT u.id,
       u.usn,
       (SELECT d.id FROM departments d WHERE d.code =
            CASE
                WHEN u.department LIKE 'Computer%'    THEN 'CSE'
                WHEN u.department LIKE 'Information%' THEN 'ISE'
                WHEN u.department LIKE 'Electronics%' THEN 'ECE'
                WHEN u.department LIKE 'Electrical%'  THEN 'EEE'
                WHEN u.department LIKE 'Mech%'        THEN 'MECH'
                WHEN u.department LIKE 'Civil%'       THEN 'CIVIL'
                ELSE 'OTHER'
            END),
       1
FROM users u
WHERE u.role = 'STUDENT' AND u.usn IS NOT NULL;

-- The old columns are no longer needed
ALTER TABLE users DROP COLUMN usn;
ALTER TABLE users DROP COLUMN department;

-- ---------------------------------------------------------------- 3. events: fee + deadline
ALTER TABLE events ADD COLUMN registration_fee DECIMAL(10,2) NOT NULL DEFAULT 0.00;
ALTER TABLE events ADD COLUMN registration_deadline DATE NULL;

-- ---------------------------------------------------------------- 4. payments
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

-- ---------------------------------------------------------------- 5. registrations: link to payment
ALTER TABLE registrations ADD COLUMN payment_id INT NULL;
ALTER TABLE registrations
    ADD CONSTRAINT fk_registration_payment
    FOREIGN KEY (payment_id) REFERENCES payments(id) ON DELETE SET NULL;

-- ---------------------------------------------------------------- 6. notifications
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

-- ---------------------------------------------------------------- 7. certificates
CREATE TABLE certificates (
    id               INT AUTO_INCREMENT PRIMARY KEY,
    registration_id  INT         NOT NULL UNIQUE,
    certificate_no   VARCHAR(30) NOT NULL UNIQUE,
    issued_at        TIMESTAMP   DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (registration_id) REFERENCES registrations(id) ON DELETE CASCADE
);

-- Done! Old student passwords (BCrypt) keep working. Restart the application.
