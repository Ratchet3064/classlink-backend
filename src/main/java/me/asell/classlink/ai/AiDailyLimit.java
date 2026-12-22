package me.asell.classlink.ai;

import java.time.Clock;
import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * At most app.ai.daily-limit AI drafts per institute per day, so a public demo (or a stuck button)
 * can't run up the API bill. Every saved draft counts, whatever happened to it later; a failed AI
 * call saves nothing, so it doesn't count.
 */
@Component
public class AiDailyLimit {

    private final AiDraftRepository aiDraftRepository;
    private final Clock clock;
    private final int limit;

    public AiDailyLimit(AiDraftRepository aiDraftRepository, Clock clock,
                        @Value("${app.ai.daily-limit:100}") int limit) {
        this.aiDraftRepository = aiDraftRepository;
        this.clock = clock;
        this.limit = limit;
    }

    /** Call in the first step of an AI request, before the AI is asked. */
    public void check() {
        long today = aiDraftRepository.countByCreatedAtGreaterThanEqual(LocalDate.now(clock).atStartOfDay());
        if (today >= limit) {
            throw new AiLimitReachedException();
        }
    }
}
