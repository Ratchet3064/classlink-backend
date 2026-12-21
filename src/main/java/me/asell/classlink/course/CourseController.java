package me.asell.classlink.course;

import jakarta.validation.Valid;
import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.course.dto.CourseRequest;
import me.asell.classlink.course.dto.CourseResponse;
import me.asell.classlink.course.dto.SetCourseActiveRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Tuition classes ("Class" in the UI). */
@RestController
@RequestMapping("/api/courses")
public class CourseController {

    private final CourseService courseService;

    public CourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public List<CourseResponse> list(@AuthenticationPrincipal CurrentUser user) {
        return courseService.listFor(user);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public CourseResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return courseService.getFor(user, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    @ResponseStatus(HttpStatus.CREATED)
    public CourseResponse create(@Valid @RequestBody CourseRequest request) {
        return courseService.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public CourseResponse update(@PathVariable Long id, @Valid @RequestBody CourseRequest request) {
        return courseService.update(id, request);
    }

    @PutMapping("/{id}/active")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public CourseResponse setActive(@PathVariable Long id, @Valid @RequestBody SetCourseActiveRequest request) {
        return courseService.setActive(id, request.active());
    }
}
