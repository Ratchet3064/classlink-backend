-- Milestone feat/fees: monthly fee invoices and payments (receipts).

-- The number the institute's next receipt gets (handed out like next_student_no).
ALTER TABLE institute ADD COLUMN next_receipt_no INT NOT NULL DEFAULT 1;

-- One receipt. It pays one or more invoices of one student, always in full.
CREATE TABLE payment (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    institute_id BIGINT        NOT NULL,
    receipt_no   VARCHAR(20)   NOT NULL,           -- e.g. R000042
    student_id   BIGINT        NOT NULL,
    total        DECIMAL(10,2) NOT NULL,           -- LKR, sum of the invoices it pays
    method       VARCHAR(20)   NOT NULL,           -- CASH, BANK_TRANSFER
    paid_at      DATETIME(6)   NOT NULL,
    received_by  BIGINT        NOT NULL,           -- the staff member who took the money
    PRIMARY KEY (id),
    CONSTRAINT uq_payment_institute_receipt UNIQUE (institute_id, receipt_no),
    CONSTRAINT fk_payment_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_payment_student FOREIGN KEY (student_id) REFERENCES student (id),
    CONSTRAINT fk_payment_received_by FOREIGN KEY (received_by) REFERENCES app_user (id)
);

-- What one student owes for one class for one month.
CREATE TABLE fee_invoice (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    institute_id BIGINT        NOT NULL,
    student_id   BIGINT        NOT NULL,
    course_id    BIGINT        NOT NULL,
    month        VARCHAR(7)    NOT NULL,           -- 2026-12
    amount       DECIMAL(10,2) NOT NULL,           -- the class fee when the invoice was created
    status       VARCHAR(10)   NOT NULL,           -- UNPAID, PAID, WAIVED
    payment_id   BIGINT        NULL,               -- set when PAID
    waive_reason VARCHAR(255)  NULL,               -- set when WAIVED
    created_at   DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    -- The database itself guarantees that nobody is charged twice for the same class and month.
    CONSTRAINT uq_fee_invoice_student_course_month UNIQUE (student_id, course_id, month),
    CONSTRAINT fk_fee_invoice_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_fee_invoice_student FOREIGN KEY (student_id) REFERENCES student (id),
    CONSTRAINT fk_fee_invoice_course FOREIGN KEY (course_id) REFERENCES course (id),
    CONSTRAINT fk_fee_invoice_payment FOREIGN KEY (payment_id) REFERENCES payment (id),
    INDEX ix_fee_invoice_month (institute_id, month, status)
);
