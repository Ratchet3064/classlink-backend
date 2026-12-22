package me.asell.classlink.user;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import me.asell.classlink.audit.AuditService;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.tenant.DemoGuard;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    /** The accounts shown on the owner's Staff page. */
    public static final Set<Role> STAFF_ROLES = Set.of(Role.OWNER, Role.STAFF, Role.TEACHER);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final DemoGuard demoGuard;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder, AuditService auditService,
                       DemoGuard demoGuard) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.demoGuard = demoGuard;
    }

    /** Emails are compared case-insensitively, so we always store and look them up in lowercase. */
    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    /** Creates a user in the current institute (institute_id is filled in by Hibernate). */
    @Transactional
    public AppUser createUser(String fullName, String email, String rawPassword, Role role) {
        return createUser(fullName, email, null, rawPassword, role);
    }

    /**
     * Creates a user in the current institute. {@code email} may be null only for a STUDENT,
     * who logs in with their student code instead.
     */
    @Transactional
    public AppUser createUser(String fullName, String email, String phone, String rawPassword, Role role) {
        String normalizedEmail = isBlank(email) ? null : normalizeEmail(email);
        if (normalizedEmail == null && role != Role.STUDENT) {
            throw new BadRequestException("An email address is required");
        }
        if (normalizedEmail != null && userRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("A user with this email already exists");
        }
        AppUser user = new AppUser(normalizedEmail, passwordEncoder.encode(rawPassword), fullName.trim(), role);
        user.changeDetails(fullName.trim(), blankToNull(phone));
        return userRepository.save(user);
    }

    /** The owner adds an office staff member or a teacher. Students and parents are added with a student. */
    @Transactional
    public AppUser createStaffMember(String fullName, String email, String phone, String rawPassword, Role role) {
        if (role != Role.STAFF && role != Role.TEACHER) {
            throw new BadRequestException("Only staff and teacher accounts can be added here");
        }
        return createUser(fullName, email, phone, rawPassword, role);
    }

    @Transactional(readOnly = true)
    public List<AppUser> listStaff() {
        return userRepository.findByRoleInOrderByFullNameAsc(STAFF_ROLES);
    }

    @Transactional(readOnly = true)
    public List<AppUser> listActiveTeachers() {
        return userRepository.findByRoleAndActiveTrueOrderByFullNameAsc(Role.TEACHER);
    }

    @Transactional(readOnly = true)
    public List<AppUser> searchParents(String query) {
        return userRepository.searchParents(query.trim(), PageRequest.of(0, 20));
    }

    @Transactional
    public AppUser updateDetails(CurrentUser actor, Long userId, String fullName, String phone) {
        AppUser user = findManageable(actor, userId);
        user.changeDetails(fullName.trim(), blankToNull(phone));
        return user;
    }

    /**
     * Activates or deactivates a login. A deactivated user cannot log in, and their open sessions
     * stop working at the next request (JwtAuthFilter reloads the user). Written to the audit log.
     */
    @Transactional
    public AppUser setActive(CurrentUser actor, Long userId, boolean active) {
        if (actor.id().equals(userId)) {
            throw new BadRequestException("You cannot deactivate your own account");
        }
        AppUser user = findManageable(actor, userId);
        demoGuard.requireNotDemo();
        if (user.isActive() != active) {
            auditService.record(active ? "USER_ACTIVATED" : "USER_DEACTIVATED", "app_user", user.getId(),
                    Map.of("active", user.isActive()), Map.of("active", active), null);
            user.setActive(active);
        }
        return user;
    }

    /** For a user who forgot their password: staff set a new one and tell the person. */
    @Transactional
    public void resetPassword(CurrentUser actor, Long userId, String newPassword) {
        AppUser user = findManageable(actor, userId);
        demoGuard.requireNotDemo();
        user.changePasswordHash(passwordEncoder.encode(newPassword));
    }

    @Transactional
    public void changePassword(Long userId, String currentPassword, String newPassword) {
        demoGuard.requireNotDemo();
        AppUser user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("User not found"));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BadRequestException("Current password is incorrect");
        }
        user.changePasswordHash(passwordEncoder.encode(newPassword));
        // No save() needed: the entity is managed, so the change is written when the transaction commits.
    }

    /**
     * Who may manage whose account: the OWNER manages staff, teachers, students and parents;
     * STAFF manage students and parents only. Nobody manages an OWNER here.
     */
    private AppUser findManageable(CurrentUser actor, Long userId) {
        AppUser user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("User not found"));
        boolean allowed = switch (actor.role()) {
            case OWNER -> user.getRole() != Role.OWNER;
            case STAFF -> user.getRole() == Role.STUDENT || user.getRole() == Role.PARENT;
            default -> false;
        };
        if (!allowed) {
            throw new AccessDeniedException("You cannot change this account");
        }
        return user;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }
}
