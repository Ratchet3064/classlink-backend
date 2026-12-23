package me.asell.classlink.ai;

import java.time.Clock;
import java.time.LocalDate;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteRepository;
import me.asell.classlink.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * A daily number of AI drafts per institute, so a public demo (or a stuck button) can't run up the API
 * bill: app.ai.daily-limit for normal institutes, app.ai.demo-daily-limit for the public demo ones.
 * Every saved AI draft counts, whatever happened to it later; a failed AI call saves nothing, and the
 * demo's pre-written examples are not AI drafts, so neither counts.
 */
@Component
public class AiDailyLimit {

    /** Today's use: {@code used} AI drafts of at most {@code limit}. */
    public record Usage(int used, int limit) {
        public boolean reached() {
            return used >= limit;
        }
    }

    private final AiDraftRepository aiDraftRepository;
    private final InstituteRepository instituteRepository;
    private final Clock clock;
    private final int limit;
    private final int demoLimit;

    public AiDailyLimit(AiDraftRepository aiDraftRepository, InstituteRepository instituteRepository, Clock clock,
                        @Value("${app.ai.daily-limit:100}") int limit,
                        @Value("${app.ai.demo-daily-limit:20}") int demoLimit) {
        this.aiDraftRepository = aiDraftRepository;
        this.instituteRepository = instituteRepository;
        this.clock = clock;
        this.limit = limit;
        this.demoLimit = demoLimit;
    }

    /**
     * The current institute's use of the AI today. "Today" is the Sri Lankan date from the app's Clock
     * (Asia/Colombo), and AiDraft.createdAt comes from the same Clock, so the two always agree, even on
     * a machine whose own time zone is UTC.
     */
    public Usage usage() {
        boolean demo = instituteRepository.findById(TenantContext.get()).map(Institute::isDemo).orElse(false);
        long used = aiDraftRepository.countByCreatedAtGreaterThanEqualAndDemoExampleFalse(
                LocalDate.now(clock).atStartOfDay());
        return new Usage((int) used, demo ? demoLimit : limit);
    }

    /** Call in the first step of an AI request, before the AI is asked. */
    public void check() {
        if (usage().reached()) {
            throw new AiLimitReachedException();
        }
    }
}
