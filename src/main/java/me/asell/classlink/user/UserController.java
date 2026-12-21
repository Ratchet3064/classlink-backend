package me.asell.classlink.user;

import jakarta.validation.Valid;
import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.user.dto.CreateUserRequest;
import me.asell.classlink.user.dto.ResetPasswordRequest;
import me.asell.classlink.user.dto.SetActiveRequest;
import me.asell.classlink.user.dto.UpdateUserRequest;
import me.asell.classlink.user.dto.UserResponse;
import me.asell.classlink.user.dto.UserSummary;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Login accounts. The owner manages staff and teachers; staff can help students and parents. */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** Owner, staff and teachers (the Staff page). */
    @GetMapping
    @PreAuthorize("hasRole('OWNER')")
    public List<UserResponse> listStaff() {
        return userService.listStaff().stream().map(UserResponse::of).toList();
    }

    @PostMapping
    @PreAuthorize("hasRole('OWNER')")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse create(@Valid @RequestBody CreateUserRequest request) {
        AppUser user = userService.createStaffMember(
                request.fullName(), request.email(), request.phone(), request.password(), request.role());
        return UserResponse.of(user);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('OWNER')")
    public UserResponse update(@AuthenticationPrincipal CurrentUser actor, @PathVariable Long id,
                               @Valid @RequestBody UpdateUserRequest request) {
        return UserResponse.of(userService.updateDetails(actor, id, request.fullName(), request.phone()));
    }

    /** Which accounts each role may change is decided in UserService. */
    @PutMapping("/{id}/active")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public UserResponse setActive(@AuthenticationPrincipal CurrentUser actor, @PathVariable Long id,
                                  @Valid @RequestBody SetActiveRequest request) {
        return UserResponse.of(userService.setActive(actor, id, request.active()));
    }

    @PutMapping("/{id}/password")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public ResponseEntity<Void> resetPassword(@AuthenticationPrincipal CurrentUser actor, @PathVariable Long id,
                                              @Valid @RequestBody ResetPasswordRequest request) {
        userService.resetPassword(actor, id, request.newPassword());
        return ResponseEntity.noContent().build();
    }

    /** Active teachers, for the teacher drop-down on the class form. */
    @GetMapping("/teachers")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public List<UserSummary> teachers() {
        return userService.listActiveTeachers().stream().map(UserSummary::of).toList();
    }

    /** Find an existing parent (e.g. to link a younger sibling). At most 20 results. */
    @GetMapping("/parents")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public List<UserResponse> searchParents(@RequestParam(defaultValue = "") String q) {
        return userService.searchParents(q).stream().map(UserResponse::of).toList();
    }
}
