package me.asell.classlink.auth;

import jakarta.validation.Valid;
import me.asell.classlink.auth.dto.ChangePasswordRequest;
import me.asell.classlink.auth.dto.LoginRequest;
import me.asell.classlink.auth.dto.MeResponse;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.tenant.InstituteService;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.UserRepository;
import me.asell.classlink.user.UserService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final JwtService jwtService;
    private final AuthCookies authCookies;
    private final UserService userService;
    private final UserRepository userRepository;
    private final InstituteService instituteService;

    public AuthController(AuthService authService, JwtService jwtService, AuthCookies authCookies,
                          UserService userService, UserRepository userRepository,
                          InstituteService instituteService) {
        this.authService = authService;
        this.jwtService = jwtService;
        this.authCookies = authCookies;
        this.userService = userService;
        this.userRepository = userRepository;
        this.instituteService = instituteService;
    }

    /** Checks the password and sets the CL_SESSION cookie. */
    @PostMapping("/login")
    @PreAuthorize("permitAll()")
    public ResponseEntity<MeResponse> login(@Valid @RequestBody LoginRequest request) {
        AppUser user = authService.login(request.login(), request.password());
        String token = jwtService.createToken(user);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, authCookies.create(token).toString())
                .body(MeResponse.of(user, instituteService.getCurrent()));
    }

    /** Deletes the cookie. Nothing is stored on the server, so this is all logging out needs. */
    @PostMapping("/logout")
    @PreAuthorize("permitAll()")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, authCookies.clear().toString())
                .build();
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public MeResponse me(@AuthenticationPrincipal CurrentUser currentUser) {
        AppUser user = userRepository.findById(currentUser.id())
                .orElseThrow(() -> new NotFoundException("User not found"));
        return MeResponse.of(user, instituteService.getCurrent());
    }

    @PutMapping("/password")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal CurrentUser currentUser,
                                               @Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(currentUser.id(), request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    /**
     * Makes sure the browser has an XSRF-TOKEN cookie. The frontend calls this before its first
     * POST/PUT/DELETE, then copies the cookie value into the X-XSRF-TOKEN header (see SecurityConfig).
     */
    @GetMapping("/csrf")
    @PreAuthorize("permitAll()")
    public ResponseEntity<Void> csrf(CsrfToken token) {
        token.getToken(); // reading the token makes Spring Security write the cookie
        return ResponseEntity.noContent().build();
    }
}
