package me.asell.classlink.ai;

/** The four kinds of AI text (spec.md section 5: A1, A2 and the two parts of A3). */
public enum AiDraftType {
    /** A1: why a student was flagged as at risk. For staff and teachers only; never reviewed. */
    RISK_EXPLANATION,
    /** A2: a month's progress summary for the parent. Shown only after a teacher approves it. */
    PROGRESS_SUMMARY,
    /** A3: feedback on one mark. The teacher copies it into the feedback box themselves. */
    FEEDBACK,
    /** A3: questions and a marking guide for a new paper. */
    PAPER
}
