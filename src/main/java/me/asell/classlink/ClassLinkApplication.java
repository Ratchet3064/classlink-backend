package me.asell.classlink;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

// UserDetailsServiceAutoConfiguration is excluded: we check passwords ourselves (AuthService),
// so we don't want Spring Boot's default in-memory user with a generated password.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class ClassLinkApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClassLinkApplication.class, args);
    }
}
