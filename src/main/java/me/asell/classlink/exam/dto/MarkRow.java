package me.asell.classlink.exam.dto;

import java.math.BigDecimal;

/** One line of the marks grid. score null = absent (no mark). */
public record MarkRow(Long studentId, String studentCode, String studentName, BigDecimal score, String feedback) {
}
