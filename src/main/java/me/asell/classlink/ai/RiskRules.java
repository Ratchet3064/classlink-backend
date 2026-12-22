package me.asell.classlink.ai;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Who is at risk of falling behind (spec.md A1). Plain rules with points, no AI, so the result is the
 * same every time and easy to explain. The AI only puts the reasons into words afterwards.
 *
 * <pre>
 * Attendance in the last 4 weeks (at least 2 closed sessions): below 50 % = 3 points, below 75 % = 2
 * Overdue fees (office only):                                    1 invoice = 1 point,  2 or more = 2
 * Latest paper below 40 %:                                                                2 points
 * Latest paper 15 or more points below the earlier average (last 3 months):               1 point
 * Flagged at 3 points or more.
 * </pre>
 */
public final class RiskRules {

    public static final int FLAG_AT = 3;
    public static final int MIN_SESSIONS = 2;

    private static final BigDecimal LOW_PAPER = BigDecimal.valueOf(40);
    private static final BigDecimal BIG_DROP = BigDecimal.valueOf(15);

    /**
     * What the rules look at.
     *
     * @param overdueInvoices null when the user may not see fees (teachers)
     * @param latest          the newest paper the student sat, or null
     * @param earlierAverage  the average % of the papers before it, or null if there were none
     */
    public record Facts(int present, int sessions, Integer overdueInvoices, PaperScore latest,
                        BigDecimal earlierAverage) {
    }

    public record PaperScore(String title, BigDecimal percent) {
    }

    public record Assessment(int score, List<String> reasons) {

        public boolean flagged() {
            return score >= FLAG_AT;
        }
    }

    private RiskRules() {
    }

    public static Assessment assess(Facts facts) {
        int score = 0;
        List<String> reasons = new ArrayList<>();

        if (facts.sessions() >= MIN_SESSIONS) {
            int rate = facts.present() * 100 / facts.sessions();
            int points = rate < 50 ? 3 : rate < 75 ? 2 : 0;
            if (points > 0) {
                score += points;
                reasons.add("Present at %d of %d classes in the last 4 weeks".formatted(
                        facts.present(), facts.sessions()));
            }
        }

        Integer overdue = facts.overdueInvoices();
        if (overdue != null && overdue > 0) {
            score += overdue == 1 ? 1 : 2;
            reasons.add(overdue == 1 ? "1 fee overdue" : overdue + " fees overdue");
        }

        // Both paper rules are about the latest paper, so they share one line.
        PaperScore latest = facts.latest();
        boolean low = latest != null && latest.percent().compareTo(LOW_PAPER) < 0;
        boolean bigDrop = latest != null && facts.earlierAverage() != null
                && facts.earlierAverage().subtract(latest.percent()).compareTo(BIG_DROP) >= 0;
        if (low) {
            score += 2;
        }
        if (bigDrop) {
            score += 1;
        }
        if (low || bigDrop) {
            String line = "Latest paper (%s): %s%%".formatted(latest.title(), plain(latest.percent()));
            if (bigDrop) {
                line += ", earlier average %s%%".formatted(plain(facts.earlierAverage()));
            }
            reasons.add(line);
        }
        return new Assessment(score, List.copyOf(reasons));
    }

    /** 32.0 -> "32", 32.5 -> "32.5". */
    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
