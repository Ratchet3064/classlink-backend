-- Milestone feat/classes-students: halls, classes (course), timetable, students, enrolment, audit log.
-- Every table except institute is tenant-scoped by institute_id (filled in by Hibernate @TenantId).

-- Student codes look like RC-00042: the institute's prefix + a running number per institute.
ALTER TABLE institute
    ADD COLUMN student_code_prefix VARCHAR(4) NULL,
    ADD COLUMN next_student_no     INT        NOT NULL DEFAULT 1;
UPDATE institute SET student_code_prefix = UPPER(LEFT(slug, 2));
ALTER TABLE institute MODIFY student_code_prefix VARCHAR(4) NOT NULL;

-- Students log in with their student code, so a student's login may have no email.
-- (A UNIQUE index allows any number of NULLs in MySQL.)
ALTER TABLE app_user MODIFY email VARCHAR(160) NULL;

CREATE TABLE hall (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    institute_id BIGINT      NOT NULL,
    name         VARCHAR(80) NOT NULL,
    capacity     INT         NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_hall_institute FOREIGN KEY (institute_id) REFERENCES institute (id)
);

-- A tuition class. Called "Class" in the UI; "course" here because class is a Java keyword.
CREATE TABLE course (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    institute_id BIGINT        NOT NULL,
    name         VARCHAR(120)  NOT NULL,
    subject      VARCHAR(80)   NOT NULL,
    grade        INT           NOT NULL,           -- 1 to 13
    teacher_id   BIGINT        NOT NULL,           -- app_user with role TEACHER
    hall_id      BIGINT        NULL,               -- usual hall; NULL = not decided / online
    monthly_fee  DECIMAL(10,2) NOT NULL,           -- LKR
    active       BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at   DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_course_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_course_teacher FOREIGN KEY (teacher_id) REFERENCES app_user (id),
    CONSTRAINT fk_course_hall FOREIGN KEY (hall_id) REFERENCES hall (id)
);

-- The weekly timetable of a class: one row per slot, e.g. SATURDAY 08:00-10:00.
CREATE TABLE course_schedule (
    id           BIGINT     NOT NULL AUTO_INCREMENT,
    institute_id BIGINT     NOT NULL,
    course_id    BIGINT     NOT NULL,
    day_of_week  VARCHAR(9) NOT NULL,              -- MONDAY ... SUNDAY
    start_time   TIME       NOT NULL,
    end_time     TIME       NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_course_schedule_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_course_schedule_course FOREIGN KEY (course_id) REFERENCES course (id)
);

CREATE TABLE student (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    institute_id   BIGINT       NOT NULL,
    student_code   VARCHAR(20)  NOT NULL,          -- e.g. RC-00042; also the student's login name
    full_name      VARCHAR(120) NOT NULL,
    grade          INT          NOT NULL,
    exam_year      INT          NULL,              -- year of the O/L or A/L exam
    school         VARCHAR(120) NULL,
    phone          VARCHAR(30)  NULL,
    user_id        BIGINT       NULL,              -- the student's own login (optional)
    parent_user_id BIGINT       NULL,              -- parent login; one parent can have several children
    active         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at     DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_student_institute_code UNIQUE (institute_id, student_code),
    CONSTRAINT uq_student_user UNIQUE (user_id),
    CONSTRAINT fk_student_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_student_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT fk_student_parent FOREIGN KEY (parent_user_id) REFERENCES app_user (id)
);

CREATE TABLE enrollment (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    institute_id BIGINT      NOT NULL,
    student_id   BIGINT      NOT NULL,
    course_id    BIGINT      NOT NULL,
    enrolled_on  DATE        NOT NULL,
    left_on      DATE        NULL,
    status       VARCHAR(10) NOT NULL,             -- ACTIVE, LEFT
    PRIMARY KEY (id),
    CONSTRAINT uq_enrollment_student_course UNIQUE (student_id, course_id),
    CONSTRAINT fk_enrollment_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_enrollment_student FOREIGN KEY (student_id) REFERENCES student (id),
    CONSTRAINT fk_enrollment_course FOREIGN KEY (course_id) REFERENCES course (id)
);

-- Who changed what, when and why. Rows are only ever inserted, never updated or deleted.
CREATE TABLE audit_log (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    institute_id  BIGINT       NOT NULL,
    actor_user_id BIGINT       NULL,               -- NULL = done by the system
    action        VARCHAR(40)  NOT NULL,           -- e.g. USER_DEACTIVATED, FEE_WAIVED
    entity_type   VARCHAR(40)  NOT NULL,           -- e.g. app_user, fee_invoice
    entity_id     BIGINT       NOT NULL,
    old_value     TEXT         NULL,               -- JSON
    new_value     TEXT         NULL,               -- JSON
    reason        VARCHAR(255) NULL,
    created_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_audit_log_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_audit_log_actor FOREIGN KEY (actor_user_id) REFERENCES app_user (id),
    INDEX ix_audit_log_entity (entity_type, entity_id)
);
