package me.asell.classlink.exam.dto;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/**
 * One student's papers in one class, oldest first (for the progress chart), and the progress
 * summaries a teacher approved, newest month first.
 */
public record CourseResults(Long courseId, String courseName, Long studentId, String studentName,
                            List<PaperResult> papers, List<Summary> summaries) {

    /** An approved progress summary: the teacher's final text. demoExample: written in advance for the demo. */
    public record Summary(YearMonth month, String content, LocalDateTime approvedAt, boolean demoExample) {
    }
}
