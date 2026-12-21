package me.asell.classlink.auth;

import java.util.Locale;
import java.util.Optional;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.UserRepository;
import me.asell.classlink.user.UserService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final String INVALID_LOGIN = "Wrong email, student code or password";

    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final PasswordEncoder passwordEncoder;
    /** Checked when the email is unknown, so a wrong email takes as long as a wrong password. */
    private final String dummyHash;

    public AuthService(UserRepository userRepository, StudentRepository studentRepository,
                       PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.studentRepository = studentRepository;
        this.passwordEncoder = passwordEncoder;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    /**
     * Checks login + password within the current institute. {@code login} is an email address, or
     * a student code for students. The same message is used for every failure, so the response
     * never reveals whether an email or code exists.
     */
    @Transactional(readOnly = true)
    public AppUser login(String login, String password) {
        Optional<AppUser> user = findUser(login.trim());
        if (user.isEmpty()) {
            passwordEncoder.matches(password, dummyHash);
            throw new BadCredentialsException(INVALID_LOGIN);
        }
        if (!passwordEncoder.matches(password, user.get().getPasswordHash()) || !user.get().isActive()) {
            throw new BadCredentialsException(INVALID_LOGIN);
        }
        return user.get();
    }

    /** Contains "@" -> an email address. Otherwise a student code, e.g. rc-00042 or RC-00042. */
    private Optional<AppUser> findUser(String login) {
        if (login.contains("@")) {
            return userRepository.findByEmail(UserService.normalizeEmail(login));
        }
        return studentRepository.findByStudentCode(login.toUpperCase(Locale.ROOT))
                .map(Student::getUser);
    }
}
