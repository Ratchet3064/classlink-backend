package me.asell.classlink.course;

import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.course.dto.CourseRequest;
import me.asell.classlink.course.dto.CourseResponse;
import me.asell.classlink.course.dto.ScheduleSlot;
import me.asell.classlink.tenant.InstituteService;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.Role;
import me.asell.classlink.user.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CourseService {

    private final CourseRepository courseRepository;
    private final HallRepository hallRepository;
    private final UserRepository userRepository;
    private final SessionGenerator sessionGenerator;
    private final InstituteService instituteService;

    public CourseService(CourseRepository courseRepository, HallRepository hallRepository,
                         UserRepository userRepository, SessionGenerator sessionGenerator,
                         InstituteService instituteService) {
        this.courseRepository = courseRepository;
        this.hallRepository = hallRepository;
        this.userRepository = userRepository;
        this.sessionGenerator = sessionGenerator;
        this.instituteService = instituteService;
    }

    // Public methods return DTOs, built inside the transaction: teacher, hall and timetable are
    // loaded lazily, and they cannot be loaded any more once the transaction has ended.

    /** OWNER and STAFF see every class (active ones first); a TEACHER sees only their own active classes. */
    @Transactional(readOnly = true)
    public List<CourseResponse> listFor(CurrentUser user) {
        List<Course> courses = user.role() == Role.TEACHER
                ? courseRepository.findByTeacherIdAndActiveTrueOrderByNameAsc(user.id())
                : courseRepository.findAllByOrderByActiveDescNameAsc();
        return courses.stream().map(CourseResponse::of).toList();
    }

    @Transactional(readOnly = true)
    public CourseResponse getFor(CurrentUser user, Long id) {
        return CourseResponse.of(findVisible(user, id));
    }

    /**
     * One class, if this user may see it: a teacher may only open their own classes.
     * Also used by other services (e.g. the class's student list); call it inside a transaction.
     */
    public Course findVisible(CurrentUser user, Long id) {
        Course course = courseRepository.findById(id).orElseThrow(() -> new NotFoundException("Class not found"));
        if (user.role() == Role.TEACHER && !course.getTeacher().getId().equals(user.id())) {
            throw new AccessDeniedException("This is not your class");
        }
        return course;
    }

    // Saving a class also updates its coming sessions. The institute lock comes first, so that the
    // nightly job or another save can't create the same session at the same moment.

    @Transactional
    public CourseResponse create(CourseRequest request) {
        validateSchedule(request.schedule());
        instituteService.lockCurrent();
        Course course = new Course(request.name().trim(), request.subject().trim(), request.grade(),
                findTeacher(request.teacherId()), findHall(request.hallId()), request.monthlyFee());
        course.replaceSchedule(request.schedule());
        courseRepository.save(course);
        sessionGenerator.syncCourse(course);
        return CourseResponse.of(course);
    }

    @Transactional
    public CourseResponse update(Long id, CourseRequest request) {
        validateSchedule(request.schedule());
        instituteService.lockCurrent();
        Course course = courseRepository.findById(id).orElseThrow(() -> new NotFoundException("Class not found"));
        course.change(request.name().trim(), request.subject().trim(), request.grade(),
                findTeacher(request.teacherId()), findHall(request.hallId()), request.monthlyFee());
        course.replaceSchedule(request.schedule());
        sessionGenerator.syncCourse(course);
        return CourseResponse.of(course);
    }

    /** Classes are never deleted (fees and attendance point at them); they are deactivated. */
    @Transactional
    public CourseResponse setActive(Long id, boolean active) {
        instituteService.lockCurrent();
        Course course = courseRepository.findById(id).orElseThrow(() -> new NotFoundException("Class not found"));
        course.setActive(active);
        sessionGenerator.syncCourse(course);
        return CourseResponse.of(course);
    }

    /**
     * findById only sees this institute's users (Hibernate @TenantId), so a teacher id from
     * another institute is simply "not found".
     */
    private AppUser findTeacher(Long teacherId) {
        return userRepository.findById(teacherId)
                .filter(user -> user.getRole() == Role.TEACHER && user.isActive())
                .orElseThrow(() -> new BadRequestException("Choose an active teacher of this institute"));
    }

    private Hall findHall(Long hallId) {
        if (hallId == null) {
            return null;
        }
        return hallRepository.findById(hallId).orElseThrow(() -> new BadRequestException("Hall not found"));
    }

    private static void validateSchedule(List<ScheduleSlot> slots) {
        for (ScheduleSlot slot : slots) {
            if (!slot.endTime().isAfter(slot.startTime())) {
                throw new BadRequestException("Each timetable slot must end after it starts");
            }
        }
    }
}
