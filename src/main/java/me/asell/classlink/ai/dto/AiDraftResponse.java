package me.asell.classlink.ai.dto;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.LocalDateTime;
import java.time.YearMonth;
import me.asell.classlink.ai.AiDraft;
import me.asell.classlink.ai.AiDraftStatus;
import me.asell.classlink.ai.AiDraftType;

/**
 * A draft for the teacher's review. {@code input} is the JSON the AI was given (sent as JSON, not as a
 * string), so the page can show the facts the text was based on. {@code demoExample}: written in advance
 * for the demo institute, not by the AI.
 */
public record AiDraftResponse(Long id, AiDraftType type, AiDraftStatus status, Long courseId, Long studentId,
                              String studentName, Long paperId, YearMonth month, String title,
                              @JsonRawValue String input, String content, boolean demoExample,
                              LocalDateTime createdAt, LocalDateTime reviewedAt) {

    /** Call inside a transaction: the student is loaded lazily. */
    public static AiDraftResponse of(AiDraft d) {
        return new AiDraftResponse(d.getId(), d.getType(), d.getStatus(),
                d.getCourse() == null ? null : d.getCourse().getId(),
                d.getStudent() == null ? null : d.getStudent().getId(),
                d.getStudent() == null ? null : d.getStudent().getFullName(),
                d.getPaper() == null ? null : d.getPaper().getId(),
                d.getMonth(), d.getTitle(), d.getInputSnapshot(), d.getContent(), d.isDemoExample(), d.getCreatedAt(),
                d.getReviewedAt());
    }
}
