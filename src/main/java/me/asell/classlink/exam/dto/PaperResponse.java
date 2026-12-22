package me.asell.classlink.exam.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import me.asell.classlink.exam.Paper;
import me.asell.classlink.exam.PaperStatistics;

/** A paper with its statistics. sat = how many students have a mark (absent ones don't count). */
public record PaperResponse(Long id, Long courseId, String courseName, String title, LocalDate heldOn,
                            int maxMarks, boolean released, LocalDateTime releasedAt,
                            int sat, BigDecimal average, BigDecimal highest, BigDecimal lowest) {

    public static PaperResponse of(Paper p, PaperStatistics stats) {
        return new PaperResponse(p.getId(), p.getCourse().getId(), p.getCourse().getName(), p.getTitle(),
                p.getHeldOn(), p.getMaxMarks(), p.isReleased(), p.getReleasedAt(),
                stats.sat(), stats.average(), stats.highest(), stats.lowest());
    }
}
