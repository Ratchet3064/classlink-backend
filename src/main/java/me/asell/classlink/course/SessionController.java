package me.asell.classlink.course;

import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.course.dto.CancelSessionRequest;
import me.asell.classlink.course.dto.GenerateSessionsResponse;
import me.asell.classlink.course.dto.MoveSessionRequest;
import me.asell.classlink.course.dto.SessionResponse;
import me.asell.classlink.course.dto.UpcomingSession;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Class sessions: the real dates on which classes are held. Attendance is in AttendanceController. */
@RestController
@RequestMapping("/api/sessions")
public class SessionController {

    private final SessionService sessionService;
    private final SessionGenerator sessionGenerator;

    public SessionController(SessionService sessionService, SessionGenerator sessionGenerator) {
        this.sessionService = sessionService;
        this.sessionGenerator = sessionGenerator;
    }

    /** With courseId: all sessions of that class. Otherwise: one day's sessions (default today). */
    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public List<SessionResponse> list(@AuthenticationPrincipal CurrentUser user,
                                      @RequestParam(required = false) LocalDate date,
                                      @RequestParam(required = false) Long courseId) {
        return courseId != null ? sessionService.ofCourse(user, courseId) : sessionService.onDate(user, date);
    }

    @GetMapping("/upcoming")
    @PreAuthorize("hasAnyRole('TEACHER','STUDENT','PARENT')")
    public List<UpcomingSession> upcoming(@AuthenticationPrincipal CurrentUser user) {
        return sessionService.upcomingFor(user);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public SessionResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return sessionService.get(user, id);
    }

    @PostMapping("/generate")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public GenerateSessionsResponse generate() {
        return new GenerateSessionsResponse(sessionGenerator.generate());
    }

    @PutMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public SessionResponse cancel(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id,
                                  @Valid @RequestBody CancelSessionRequest request) {
        return sessionService.cancel(user, id, request.reason());
    }

    @PutMapping("/{id}/move")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public SessionResponse move(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id,
                                @Valid @RequestBody MoveSessionRequest request) {
        return sessionService.move(user, id, request);
    }
}
