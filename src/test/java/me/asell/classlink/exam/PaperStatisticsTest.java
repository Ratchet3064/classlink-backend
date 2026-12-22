package me.asell.classlink.exam;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Plain arithmetic, no database. */
class PaperStatisticsTest {

    private static List<BigDecimal> scores(String... values) {
        return Arrays.stream(values).map(BigDecimal::new).toList();
    }

    @Test
    void averageHighestAndLowestOfThoseWhoSat() {
        PaperStatistics stats = PaperStatistics.of(scores("40", "30", "35.5"));
        assertThat(stats.sat()).isEqualTo(3);
        assertThat(stats.average()).isEqualByComparingTo("35.2"); // 105.5 / 3 = 35.17
        assertThat(stats.highest()).isEqualByComparingTo("40");
        assertThat(stats.lowest()).isEqualByComparingTo("30");
    }

    @Test
    void nobodySat() {
        PaperStatistics stats = PaperStatistics.of(List.of());
        assertThat(stats.sat()).isZero();
        assertThat(stats.average()).isNull();
    }

    @Test
    void equalScoresShareARank() {
        List<BigDecimal> all = scores("50", "42", "42", "30");
        assertThat(PaperStatistics.rank(new BigDecimal("50"), all)).isEqualTo(1);
        assertThat(PaperStatistics.rank(new BigDecimal("42"), all)).isEqualTo(2);
        assertThat(PaperStatistics.rank(new BigDecimal("30"), all)).isEqualTo(4);
    }

    @Test
    void percentWithOneDecimal() {
        assertThat(PaperStatistics.percent(new BigDecimal("42"), 50)).isEqualByComparingTo("84.0");
        assertThat(PaperStatistics.percent(new BigDecimal("1"), 3)).isEqualByComparingTo("33.3");
        assertThat(PaperStatistics.percent(null, 50)).isNull();
    }
}
