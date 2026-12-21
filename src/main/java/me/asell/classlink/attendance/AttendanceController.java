package me.asell.classlink.attendance;

import jakarta.validation.Valid;
import java.util.List;
import me.asell.classlink.attendance.dto.CourseAttendance;
import me.asell.classlink.attendance.dto.RosterEntry;
import me.asell.classlink.attendance.dto.ScanRequest;
import me.asell.classlink.attendance.dto.ScanResponse;
import me.asell.classlink.attendance.dto.SetAttendanceRequest;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.course.dto.SessionResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Marking and viewing attendance. Teachers only reach their own classes (checked in the services). */
@RestController
public class AttendanceController {

    private final AttendanceService attendanceService;
    private final AttendanceQueryService queryService;

    public AttendanceController(AttendanceService attendanceService, AttendanceQueryService queryService) {
        this.attendanceService = attendanceService;
        this.queryService = queryService;
    }

    @PostMapping("/api/sessions/{id}/scan")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public ScanResponse scan(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id,
                             @Valid @RequestBody ScanRequest request) {
        return attendanceService.scan(user, id, request.code());
    }

    @GetMapping("/api/sessions/{id}/attendance")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public List<RosterEntry> roster(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return attendanceService.roster(user, id);
    }

    @PutMapping("/api/sessions/{id}/attendance/{studentId}")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public RosterEntry setStatus(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id,
                                 @PathVariable Long studentId, @Valid @RequestBody SetAttendanceRequest request) {
        return attendanceService.setStatus(user, id, studentId, request.status());
    }

    @PutMapping("/api/sessions/{id}/close")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public SessionResponse close(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return attendanceService.close(user, id);
    }

    @GetMapping("/api/students/{id}/attendance")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public List<CourseAttendance> ofStudent(@PathVariable Long id) {
        return queryService.forStudent(id);
    }

    @GetMapping("/api/attendance/mine")
    @PreAuthorize("hasAnyRole('STUDENT','PARENT')")
    public List<CourseAttendance> mine(@AuthenticationPrincipal CurrentUser user) {
        return queryService.forUser(user);
    }
}
