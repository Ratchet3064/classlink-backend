package me.asell.classlink.ai.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * One flagged student on the at-risk page. {@code explanation} is the newest AI explanation this
 * user asked for, or null.
 */
public record AtRiskStudent(Long studentId, String studentCode, String fullName, int grade, List<String> courses,
                            int score, List<String> reasons, Explanation explanation) {

    public record Explanation(Long id, String content, LocalDateTime createdAt) {
    }
}
