package me.asell.classlink.demo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The texts of the demo's pre-written "AI" examples (marked demo_example, not written by the AI), so the
 * AI pages of the demo institute aren't empty before a visitor clicks. A summary is filled in from the
 * same facts a real summary would get, so it matches the student's real numbers.
 */
final class DemoTexts {

    private DemoTexts() {
    }

    /** A progress summary written from {@code AiDraftService.summaryFacts}. */
    @SuppressWarnings("unchecked")
    static String progressSummary(Map<String, Object> facts) {
        String name = (String) facts.get("firstName");
        StringBuilder text = new StringBuilder();
        text.append("%s came to %s of %s %s classes in %s. ".formatted(name, facts.get("sessionsAttended"),
                facts.get("sessionsHeld"), facts.get("subject"), facts.get("month")));

        List<BigDecimal> percents = new ArrayList<>();
        for (Map<String, Object> paper : (List<Map<String, Object>>) facts.get("papers")) {
            BigDecimal percent = (BigDecimal) paper.get("percent");
            if (percent == null) {
                text.append("%s missed the paper \"%s\". ".formatted(name, paper.get("title")));
            } else {
                percents.add(percent);
                text.append("In the paper \"%s\", %s scored %s%% (class average %s%%). ".formatted(paper.get("title"), name,
                        whole(percent), whole((BigDecimal) paper.get("classAveragePercent"))));
            }
        }

        double average = percents.stream().mapToDouble(BigDecimal::doubleValue).average().orElse(-1);
        if (average >= 75) {
            text.append("A strong month. Working through a few past-paper questions each week will keep ")
                    .append(name).append(" at this level.");
        } else if (average >= 50) {
            text.append("Steady work. More practice with past-paper questions, especially the longer ones, ")
                    .append("will help lift the marks next month.");
        } else if (average >= 0) {
            text.append("This was a difficult month. Coming to every class and going over the questions that ")
                    .append("went wrong will help; please talk to me after class.");
        } else {
            text.append("Please make sure ").append(name).append(" sits the next paper, so we can see how the ")
                    .append("work is going.");
        }
        return text.toString();
    }

    static final String PAPER_TOPIC = "Differentiation";
    static final int PAPER_QUESTIONS = 4;
    static final int PAPER_MAX_MARKS = 50;

    /** A short paper with its marking guide, in the format a real paper draft has (Prompts.PAPER). */
    static final String PAPER = """
            Differentiation - class test (50 marks, 45 minutes)

            1. Differentiate with respect to x: (a) y = 3x^4 - 5x^2 + 7  (b) y = (2x + 1)^5. (10 marks)
            2. Find dy/dx when y = x^2 sin x, and the gradient of the curve at x = 0. (12 marks)
            3. The curve y = x^3 - 6x^2 + 9x + 2 has two turning points. Find them and say which is a \
            maximum and which is a minimum. (14 marks)
            4. A rectangular sheet of 24 cm by 9 cm has equal squares of side x cm cut from its corners and is \
            folded into an open box. Show that the volume is V = x(24 - 2x)(9 - 2x) and find the value of x \
            that gives the largest volume. (14 marks)

            Marking guide
            1. (a) 12x^3 - 10x: 4 marks (2 for each term). (b) 10(2x + 1)^4: 6 marks (3 for the chain rule, \
            3 for the answer).
            2. Product rule set up: 4 marks; dy/dx = 2x sin x + x^2 cos x: 4 marks; gradient 0 at x = 0: 4 marks.
            3. dy/dx = 3x^2 - 12x + 9 = 0 gives x = 1 and x = 3: 6 marks; points (1, 6) and (3, 2): 4 marks; \
            second derivative 6x - 12 shows (1, 6) is a maximum and (3, 2) a minimum: 4 marks.
            4. Volume expression with a clear reason: 4 marks; dV/dx = 12x^2 - 132x + 216 = 0: 4 marks; \
            x = 2 (x = 9 is not possible): 4 marks; checking it is a maximum: 2 marks.""";

    private static String whole(BigDecimal percent) {
        return percent == null ? "-" : percent.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }
}
