package me.asell.classlink.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps the public demo institutes fresh, only when APP_DEMO_DATA=true (the live site):
 * creates them when the app starts (if missing) and rebuilds them every night at 03:00, after the
 * fee job (00:15) and the session job (00:30), so visitors' changes are gone each morning.
 */
@Component
public class DemoScheduler {

    private static final Logger log = LoggerFactory.getLogger(DemoScheduler.class);

    private final DemoDataService demoDataService;
    private final boolean enabled;

    public DemoScheduler(DemoDataService demoDataService, @Value("${app.demo.enabled:false}") boolean enabled) {
        this.demoDataService = demoDataService;
        this.enabled = enabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void createMissingDemos() {
        if (!enabled) {
            return;
        }
        try {
            demoDataService.createMissing();
        } catch (RuntimeException e) {
            // The app keeps running without the demo; the next night's rebuild tries again.
            log.error("Could not create the demo institutes", e);
        }
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Colombo")
    public void rebuildDemos() {
        if (!enabled) {
            return;
        }
        try {
            demoDataService.rebuildAll();
        } catch (RuntimeException e) {
            log.error("Could not rebuild the demo institutes", e);
        }
    }
}
