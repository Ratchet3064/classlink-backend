package me.asell.classlink.exam;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;

/**
 * Average, highest, lowest and rank of one paper. Only students who sat it count: a student without
 * a mark is absent, which is not the same as 0. Plain arithmetic, so it is unit-tested on its own.
 */
public record PaperStatistics(int sat, BigDecimal average, BigDecimal highest, BigDecimal lowest) {

    public static PaperStatistics of(Collection<BigDecimal> scores) {
        if (scores.isEmpty()) {
            return new PaperStatistics(0, null, null, null);
        }
        BigDecimal sum = scores.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PaperStatistics(scores.size(),
                sum.divide(BigDecimal.valueOf(scores.size()), 1, RoundingMode.HALF_UP),
                scores.stream().max(BigDecimal::compareTo).orElseThrow(),
                scores.stream().min(BigDecimal::compareTo).orElseThrow());
    }

    /** 1 + the number of better scores, so equal scores share a rank: 1, 2, 2, 4. */
    public static int rank(BigDecimal score, Collection<BigDecimal> scores) {
        return 1 + (int) scores.stream().filter(other -> other.compareTo(score) > 0).count();
    }

    /** 42 of 50 -> 84.0 (one decimal). */
    public static BigDecimal percent(BigDecimal score, int maxMarks) {
        return score == null ? null
                : score.multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(maxMarks), 1, RoundingMode.HALF_UP);
    }
}
