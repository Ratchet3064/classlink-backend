-- Milestone feat/attendance: class sessions (real dates) and attendance.

-- One date on which a class is held, created from the weekly timetable (course_schedule).
CREATE TABLE course_session (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    institute_id    BIGINT       NOT NULL,
    course_id       BIGINT       NOT NULL,
    session_date    DATE         NOT NULL,
    start_time      TIME         NOT NULL,
    end_time        TIME         NOT NULL,
    hall_id         BIGINT       NULL,
    status          VARCHAR(10)  NOT NULL,            -- SCHEDULED, CANCELLED, CLOSED
    moved           BOOLEAN      NOT NULL DEFAULT FALSE,
    note            VARCHAR(255) NULL,                -- why it was cancelled or moved
    -- The timetable slot this session came from. Never changes, also not when the session is moved:
    -- that is how we know the slot already has a session and must not get a second one.
    scheduled_date  DATE         NOT NULL,
    scheduled_start TIME         NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_course_session_slot UNIQUE (course_id, scheduled_date, scheduled_start),
    CONSTRAINT fk_course_session_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_course_session_course FOREIGN KEY (course_id) REFERENCES course (id),
    CONSTRAINT fk_course_session_hall FOREIGN KEY (hall_id) REFERENCES hall (id),
    INDEX ix_course_session_date (institute_id, session_date)
);

-- One student at one session. No row = not marked yet.
CREATE TABLE attendance (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    institute_id BIGINT      NOT NULL,
    session_id   BIGINT      NOT NULL,
    student_id   BIGINT      NOT NULL,
    status       VARCHAR(10) NOT NULL,                -- PRESENT, ABSENT
    method       VARCHAR(10) NOT NULL,                -- DOOR (scan), MANUAL (by hand), AUTO (absent when closed)
    marked_at    DATETIME(6) NOT NULL,
    marked_by    BIGINT      NULL,                    -- NULL = closed by the nightly job
    PRIMARY KEY (id),
    -- The database itself guarantees one mark per student and session.
    CONSTRAINT uq_attendance_session_student UNIQUE (session_id, student_id),
    CONSTRAINT fk_attendance_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_attendance_session FOREIGN KEY (session_id) REFERENCES course_session (id),
    CONSTRAINT fk_attendance_student FOREIGN KEY (student_id) REFERENCES student (id),
    CONSTRAINT fk_attendance_marked_by FOREIGN KEY (marked_by) REFERENCES app_user (id)
);
