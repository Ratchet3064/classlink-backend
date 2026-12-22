-- Milestone feat/ai: texts written by the AI. The AI never changes any other table: everything it
-- writes is a row here, and a teacher decides what happens to it.

CREATE TABLE ai_draft (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    institute_id   BIGINT       NOT NULL,
    type           VARCHAR(20)  NOT NULL,            -- RISK_EXPLANATION, PROGRESS_SUMMARY, FEEDBACK, PAPER
    course_id      BIGINT       NULL,                -- NULL for at-risk explanations (about the whole student)
    student_id     BIGINT       NULL,                -- NULL for paper drafts
    paper_id       BIGINT       NULL,                -- only for feedback
    month          VARCHAR(7)   NULL,                -- only for progress summaries: 2026-12
    title          VARCHAR(200) NOT NULL,            -- a short label for lists, e.g. the paper's topic
    input_snapshot TEXT         NOT NULL,            -- JSON: exactly what was sent to the AI
    content        TEXT         NOT NULL,            -- the AI's text, later the teacher's edited text
    status         VARCHAR(10)  NOT NULL,            -- DRAFT, APPROVED, REJECTED
    created_by     BIGINT       NOT NULL,
    created_at     DATETIME(6)  NOT NULL,
    reviewed_by    BIGINT       NULL,
    reviewed_at    DATETIME(6)  NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_ai_draft_institute FOREIGN KEY (institute_id) REFERENCES institute (id),
    CONSTRAINT fk_ai_draft_course FOREIGN KEY (course_id) REFERENCES course (id),
    CONSTRAINT fk_ai_draft_student FOREIGN KEY (student_id) REFERENCES student (id),
    -- A paper without marks can be deleted; its feedback drafts go with it.
    CONSTRAINT fk_ai_draft_paper FOREIGN KEY (paper_id) REFERENCES paper (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_draft_created_by FOREIGN KEY (created_by) REFERENCES app_user (id),
    CONSTRAINT fk_ai_draft_reviewed_by FOREIGN KEY (reviewed_by) REFERENCES app_user (id),
    INDEX ix_ai_draft_course (institute_id, course_id, type, month),
    INDEX ix_ai_draft_student (institute_id, student_id, type)
);
