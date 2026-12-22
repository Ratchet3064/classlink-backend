package me.asell.classlink.exam.dto;

import java.util.List;

/** One student's papers in one class, oldest first (for the progress chart). */
public record CourseResults(Long courseId, String courseName, Long studentId, String studentName,
                            List<PaperResult> papers) {
}
