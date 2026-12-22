package me.asell.classlink.ai;

/**
 * Fixed sample texts instead of the AI (APP_AI_FAKE=true), to click through the AI pages without an
 * API key, e.g. for a local demo. Never turn it on in production: the texts are not about the student.
 */
public class SampleAiWriter implements AiWriter {

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean sample() {
        return true;
    }

    @Override
    public String write(AiDraftType type, String instructions, String input) {
        return switch (type) {
            case RISK_EXPLANATION -> "Sample text (no AI was used). Attendance has dropped over the last few weeks"
                    + " and the latest paper was below the student's usual level. A short call to the parent"
                    + " and a talk after the next class could help.";
            case PROGRESS_SUMMARY -> "Sample text (no AI was used). This month the student attended most classes"
                    + " and kept up with the work. The latest paper showed good progress on the basics."
                    + " Practising past-paper questions each week would help most next month.";
            case FEEDBACK -> "Sample text (no AI was used). A solid effort: revise the questions you lost marks"
                    + " on and try them again.";
            case PAPER -> """
                    Sample text (no AI was used).

                    1. Define the main idea of this topic in your own words. (5 marks)
                    2. Solve the worked problem given in class, showing every step. (10 marks)
                    3. Explain one real-life use of this topic. (5 marks)

                    Marking guide
                    1. A correct definition: 5 marks; partly correct: 2 marks.
                    2. Method: 6 marks; correct answer with units: 4 marks.
                    3. A relevant example: 3 marks; a clear explanation: 2 marks.""";
        };
    }
}
