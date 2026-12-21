package me.asell.classlink.course;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import me.asell.classlink.tenant.InstituteService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Turns weekly timetables into sessions with real dates, for the next 4 weeks. */
@Service
public class SessionGenerator {

    public static final int DAYS_AHEAD = 28;

    private final CourseRepository courseRepository;
    private final CourseSessionRepository sessionRepository;
    private final InstituteService instituteService;
    private final Clock clock;

    public SessionGenerator(CourseRepository courseRepository, CourseSessionRepository sessionRepository,
                            InstituteService instituteService, Clock clock) {
        this.courseRepository = courseRepository;
        this.sessionRepository = sessionRepository;
        this.instituteService = instituteService;
        this.clock = clock;
    }

    /** Creates the missing sessions of every running class and returns how many. Safe to repeat. */
    @Transactional
    public int generate() {
        return generate(LocalDateTime.now(clock));
    }

    /** The same, as seen from the given moment (the nightly job passes it in). */
    @Transactional
    public int generate(LocalDateTime now) {
        instituteService.lockCurrent();
        int created = 0;
        for (Course course : courseRepository.findByActiveTrueOrderByNameAsc()) {
            created += syncCourse(course, now);
        }
        return created;
    }

    /**
     * Makes one class's coming sessions match its timetable, and returns how many were created.
     * Only untouched sessions change: those already started, marked, moved or cancelled stay as
     * they are. The caller must hold the institute lock (InstituteService.lockCurrent()).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int syncCourse(Course course) {
        return syncCourse(course, LocalDateTime.now(clock));
    }

    private int syncCourse(Course course, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        Map<Slot, LocalTime> wanted = wantedSlots(course, now); // slot -> end time

        List<CourseSession> existing =
                sessionRepository.findByCourseIdAndScheduledDateGreaterThanEqual(course.getId(), today);
        Set<Long> marked = existing.isEmpty() ? Set.of() : new HashSet<>(
                sessionRepository.findIdsWithMarks(existing.stream().map(CourseSession::getId).toList()));
        for (CourseSession session : existing) {
            LocalTime endTime = wanted.remove(new Slot(session.getScheduledDate(), session.getScheduledStart()));
            boolean untouched = session.getStatus() == SessionStatus.SCHEDULED && !session.isMoved()
                    && !marked.contains(session.getId())
                    && session.getDate().atTime(session.getStartTime()).isAfter(now);
            if (untouched && endTime != null) {
                session.follow(endTime, course.getHall());
            } else if (untouched) {
                sessionRepository.delete(session); // this slot is no longer in the timetable
            }
        }
        // Whatever is left in "wanted" has no session yet.
        wanted.forEach((slot, endTime) ->
                sessionRepository.save(new CourseSession(course, slot.date(), slot.start(), endTime)));
        return wanted.size();
    }

    /** Every date and time the timetable gives for the next 4 weeks. Empty when the class is stopped. */
    private static Map<Slot, LocalTime> wantedSlots(Course course, LocalDateTime now) {
        Map<Slot, LocalTime> slots = new HashMap<>();
        if (!course.isActive()) {
            return slots;
        }
        for (int day = 0; day < DAYS_AHEAD; day++) {
            LocalDate date = now.toLocalDate().plusDays(day);
            for (CourseSchedule schedule : course.getSchedules()) {
                boolean over = !date.atTime(schedule.getEndTime()).isAfter(now); // earlier today
                if (schedule.getDayOfWeek() == date.getDayOfWeek() && !over) {
                    slots.put(new Slot(date, schedule.getStartTime()), schedule.getEndTime());
                }
            }
        }
        return slots;
    }

    private record Slot(LocalDate date, LocalTime start) {
    }
}
