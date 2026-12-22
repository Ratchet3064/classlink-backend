package me.asell.classlink.exam.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One paper from one student's point of view. score and percent are null when the student was
 * absent; rank is null when absent or when the institute doesn't show ranks to students.
 */
public record PaperResult(Long paperId, String title, LocalDate heldOn, int maxMarks, boolean released,
                          BigDecimal score, BigDecimal percent, BigDecimal classAverage,
                          BigDecimal classAveragePercent, Integer rank, int sat, String feedback) {
}
