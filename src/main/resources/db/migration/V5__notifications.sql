-- Milestone feat/notifications: messages in the app for students and parents.

-- One message to one user. read_at NULL = not read yet.
CREATE TABLE notification (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    institute_id      BIGINT       NOT NULL,
    recipient_user_id BIGINT       NOT NULL,
    type              VARCHAR(20)  NOT NULL,          -- ABSENT, ABSENCE_CORRECTED, FEES_OVERDUE, SESSION_CANCELLED, SESSION_MOVED
    title             VARCHAR(150) NOT NULL,
    body              VARCHAR(1000) NOT NULL,
    read_at           DATETIME(6)  NULL,
    created_at        DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_notification_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_notification_recipient FOREIGN KEY (recipient_user_id) REFERENCES app_user (id),
    INDEX ix_notification_recipient (institute_id, recipient_user_id, read_at)
);

-- When the "fees overdue" notice went out for this invoice. NULL = not yet, so it is sent once.
ALTER TABLE fee_invoice ADD COLUMN overdue_notified_at DATETIME(6) NULL;
