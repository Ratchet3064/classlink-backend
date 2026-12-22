package me.asell.classlink.exam;

import jakarta.validation.Valid;
import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.exam.dto.CourseResults;
import me.asell.classlink.exam.dto.MarksGrid;
import me.asell.classlink.exam.dto.PaperRequest;
import me.asell.classlink.exam.dto.PaperResponse;
import me.asell.classlink.exam.dto.SaveMarksRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Papers, marks and results. Office staff may look but not change: changes are for the owner and
 * the class's teacher (the service checks that a teacher only reaches their own class).
 */
@RestController
public class PaperController {

    private final PaperService paperService;
    private final ResultService resultService;

    public PaperController(PaperService paperService, ResultService resultService) {
        this.paperService = paperService;
        this.resultService = resultService;
    }

    @GetMapping("/api/courses/{courseId}/papers")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public List<PaperResponse> list(@AuthenticationPrincipal CurrentUser user, @PathVariable Long courseId) {
        return paperService.list(user, courseId);
    }

    @PostMapping("/api/courses/{courseId}/papers")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    @ResponseStatus(HttpStatus.CREATED)
    public PaperResponse create(@AuthenticationPrincipal CurrentUser user, @PathVariable Long courseId,
                                @Valid @RequestBody PaperRequest request) {
        return paperService.create(user, courseId, request);
    }

    @GetMapping("/api/papers/{id}")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public PaperResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return paperService.get(user, id);
    }

    @PutMapping("/api/papers/{id}")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    public PaperResponse update(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id,
                                @Valid @RequestBody PaperRequest request) {
        return paperService.update(user, id, request);
    }

    @DeleteMapping("/api/papers/{id}")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        paperService.delete(user, id);
    }

    @GetMapping("/api/papers/{id}/marks")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public MarksGrid grid(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return paperService.grid(user, id);
    }

    @PutMapping("/api/papers/{id}/marks")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    public MarksGrid saveMarks(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id,
                               @Valid @RequestBody SaveMarksRequest request) {
        return paperService.saveMarks(user, id, request);
    }

    @PutMapping("/api/papers/{id}/release")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    public PaperResponse release(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return paperService.release(user, id);
    }

    @GetMapping("/api/courses/{courseId}/students/{studentId}/results")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public CourseResults studentInCourse(@AuthenticationPrincipal CurrentUser user, @PathVariable Long courseId,
                                         @PathVariable Long studentId) {
        return resultService.inCourse(user, courseId, studentId);
    }

    @GetMapping("/api/students/{id}/results")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public List<CourseResults> ofStudent(@PathVariable Long id) {
        return resultService.ofStudent(id);
    }

    @GetMapping("/api/results/mine")
    @PreAuthorize("hasAnyRole('STUDENT','PARENT')")
    public List<CourseResults> mine(@AuthenticationPrincipal CurrentUser user) {
        return resultService.mine(user);
    }
}
