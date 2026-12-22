package me.asell.classlink.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import me.asell.classlink.ai.RiskRules.Assessment;
import me.asell.classlink.ai.RiskRules.Facts;
import me.asell.classlink.ai.RiskRules.PaperScore;
import org.junit.jupiter.api.Test;

/** The at-risk points, without a database. */
class RiskRulesTest {

    private static PaperScore paper(String percent) {
        return new PaperScore("Unit test", new BigDecimal(percent));
    }

    @Test
    void nothingWrongMeansNoPoints() {
        Assessment a = RiskRules.assess(new Facts(4, 4, 0, paper("80.0"), new BigDecimal("75.0")));
        assertThat(a.score()).isZero();
        assertThat(a.reasons()).isEmpty();
        assertThat(a.flagged()).isFalse();
    }

    @Test
    void attendanceBelowHalfIsEnoughToBeFlagged() {
        Assessment a = RiskRules.assess(new Facts(1, 4, null, null, null));
        assertThat(a.score()).isEqualTo(3);
        assertThat(a.flagged()).isTrue();
        assertThat(a.reasons()).containsExactly("Present at 1 of 4 classes in the last 4 weeks");
    }

    @Test
    void attendanceBelowThreeQuartersGivesTwoPoints() {
        assertThat(RiskRules.assess(new Facts(2, 4, null, null, null)).score()).isEqualTo(2); // 50 %
        assertThat(RiskRules.assess(new Facts(3, 4, null, null, null)).score()).isZero();     // 75 %
    }

    @Test
    void oneMissedSessionIsNotEnoughToJudge() {
        assertThat(RiskRules.assess(new Facts(0, 1, null, null, null)).score()).isZero();
    }

    @Test
    void overdueFeesCountOnlyWhenTheUserMaySeeThem() {
        assertThat(RiskRules.assess(new Facts(0, 0, 1, null, null)).reasons()).containsExactly("1 fee overdue");
        assertThat(RiskRules.assess(new Facts(0, 0, 3, null, null)).score()).isEqualTo(2);
        assertThat(RiskRules.assess(new Facts(0, 0, null, null, null)).reasons()).isEmpty(); // a teacher
    }

    @Test
    void aLowLatestPaperAndABigDropAddUp() {
        Assessment a = RiskRules.assess(new Facts(0, 0, null, paper("32.0"), new BigDecimal("61.5")));
        assertThat(a.score()).isEqualTo(3);
        // One line for the latest paper, even when both paper rules apply.
        assertThat(a.reasons()).containsExactly("Latest paper (Unit test): 32%, earlier average 61.5%");
    }

    @Test
    void aBigDropAloneNamesThePaperToo() {
        Assessment a = RiskRules.assess(new Facts(0, 0, null, paper("55.0"), new BigDecimal("80.0")));
        assertThat(a.score()).isEqualTo(1);
        assertThat(a.reasons()).containsExactly("Latest paper (Unit test): 55%, earlier average 80%");
    }

    @Test
    void aSmallDropDoesNotCount() {
        assertThat(RiskRules.assess(new Facts(0, 0, null, paper("70.0"), new BigDecimal("84.9"))).score()).isZero();
        assertThat(RiskRules.assess(new Facts(0, 0, null, paper("70.0"), new BigDecimal("85.0"))).score()).isEqualTo(1);
    }

    @Test
    void theFirstNameSkipsInitials() {
        assertThat(AiFacts.firstName("K. A. Kasun Perera")).isEqualTo("Kasun");
        assertThat(AiFacts.firstName("W.M. Dilini")).isEqualTo("Dilini");
        assertThat(AiFacts.firstName("  Nimal  Silva ")).isEqualTo("Nimal");
        assertThat(AiFacts.firstName("A.")).isEqualTo("A.");
    }
}
