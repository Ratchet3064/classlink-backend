package me.asell.classlink.auth;

import java.util.Optional;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.UserRepository;
import me.asell.classlink.user.UserService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final String INVALID_LOGIN = "Invalid email or password";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    /** Checked when the email is unknown, so a wrong email takes as long as a wrong password. */
    private final String dummyHash;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    /**
     * Checks email + password within the current institute. The same message is used for every
     * failure, so the response never reveals whether an email is registered.
     */
    @Transactional(readOnly = true)
    public AppUser login(String email, String password) {
        Optional<AppUser> user = userRepository.findByEmail(UserService.normalizeEmail(email));
        if (user.isEmpty()) {
            passwordEncoder.matches(password, dummyHash);
            throw new BadCredentialsException(INVALID_LOGIN);
        }
        if (!passwordEncoder.matches(password, user.get().getPasswordHash()) || !user.get().isActive()) {
            throw new BadCredentialsException(INVALID_LOGIN);
        }
        return user.get();
    }
}
