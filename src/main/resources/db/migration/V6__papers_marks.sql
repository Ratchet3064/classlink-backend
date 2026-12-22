-- Milestone feat/papers-marks: papers, marks and class materials.

-- One test or exam of a class. Students and parents see its marks only once released_at is set.
CREATE TABLE paper (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    institute_id BIGINT       NOT NULL,
    course_id    BIGINT       NOT NULL,
    title        VARCHAR(150) NOT NULL,
    held_on      DATE         NOT NULL,
    max_marks    INT          NOT NULL,
    released_at  DATETIME(6)  NULL,                  -- NULL = results not released yet
    created_by   BIGINT       NOT NULL,
    created_at   DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_paper_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_paper_course FOREIGN KEY (course_id) REFERENCES course (id),
    CONSTRAINT fk_paper_created_by FOREIGN KEY (created_by) REFERENCES app_user (id),
    INDEX ix_paper_course (institute_id, course_id, held_on)
);

-- One student's mark for one paper. No row = the student did not sit the paper (absent).
CREATE TABLE mark (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    institute_id BIGINT        NOT NULL,
    paper_id     BIGINT        NOT NULL,
    student_id   BIGINT        NOT NULL,
    score        DECIMAL(5, 1) NOT NULL,             -- 0 to max_marks, in half marks
    feedback     VARCHAR(1000) NULL,
    updated_at   DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_mark_paper_student UNIQUE (paper_id, student_id),
    CONSTRAINT fk_mark_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_mark_paper FOREIGN KEY (paper_id) REFERENCES paper (id),
    CONSTRAINT fk_mark_student FOREIGN KEY (student_id) REFERENCES student (id)
);

-- A file for a class. The bytes are on disk (APP_UPLOAD_DIR/<institute_id>/<storage_key>),
-- never under the name the user gave it.
CREATE TABLE material (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    institute_id BIGINT       NOT NULL,
    course_id    BIGINT       NOT NULL,
    title        VARCHAR(150) NOT NULL,
    file_name    VARCHAR(255) NOT NULL,              -- the original name, used for the download
    content_type VARCHAR(50)  NOT NULL,              -- application/pdf, image/jpeg or image/png
    size_bytes   BIGINT       NOT NULL,
    storage_key  VARCHAR(36)  NOT NULL,              -- a random UUID: the file's name on disk
    uploaded_by  BIGINT       NOT NULL,
    created_at   DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_material_storage_key UNIQUE (storage_key),
    CONSTRAINT fk_material_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_material_course FOREIGN KEY (course_id) REFERENCES course (id),
    CONSTRAINT fk_material_uploaded_by FOREIGN KEY (uploaded_by) REFERENCES app_user (id)
);
