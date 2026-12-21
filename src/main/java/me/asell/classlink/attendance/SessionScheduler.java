package me.asell.classlink.attendance;

import java.time.Clock;
import java.time.LocalDateTime;
import me.asell.classlink.course.SessionGenerator;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteRepository;
import me.asell.classlink.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Every night at 00:30, for every institute: closes yesterday's forgotten sessions and creates the
 * sessions for 4 weeks ahead. Works like FeeScheduler: one tenant and one transaction at a time.
 */
@Component
public class SessionScheduler {

    private static final Logger log = LoggerFactory.getLogger(SessionScheduler.class);

    private final InstituteRepository instituteRepository;
    private final AttendanceService attendanceService;
    private final SessionGenerator sessionGenerator;
    private final Clock clock;

    public SessionScheduler(InstituteRepository instituteRepository, AttendanceService attendanceService,
                            SessionGenerator sessionGenerator, Clock clock) {
        this.instituteRepository = instituteRepository;
        this.attendanceService = attendanceService;
        this.sessionGenerator = sessionGenerator;
        this.clock = clock;
    }

    @Scheduled(cron = "0 30 0 * * *", zone = "Asia/Colombo")
    public void closeAndCreateSessions() {
        LocalDateTime now = LocalDateTime.now(clock);
        for (Institute institute : instituteRepository.findByActiveTrue()) {
            try {
                int closed = TenantContext.runAs(institute.getId(),
                        () -> attendanceService.closeForgotten(now.toLocalDate()));
                int created = TenantContext.runAs(institute.getId(), () -> sessionGenerator.generate(now));
                if (closed > 0 || created > 0) {
                    log.info("{}: closed {} sessions, created {}", institute.getSlug(), closed, created);
                }
            } catch (RuntimeException e) {
                // One institute's problem must not stop the others.
                log.error("Could not update the sessions of {}", institute.getSlug(), e);
            }
        }
    }
}
