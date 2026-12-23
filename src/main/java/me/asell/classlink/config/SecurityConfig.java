package me.asell.classlink.config;

import me.asell.classlink.auth.AuthCookies;
import me.asell.classlink.auth.JwtAuthFilter;
import me.asell.classlink.auth.JwtService;
import me.asell.classlink.common.ApiErrorWriter;
import me.asell.classlink.user.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * Security rules for the API.
 *
 * Order of work on each request:
 *   TenantFilter (which institute?) -> JwtAuthFilter (who is logged in?)
 *   -> AdminTokenFilter (only /api/platform/admin/**: the platform owner's token) -> CSRF check
 *   -> URL rules below -> @PreAuthorize on the controller method (which roles?).
 */
@Configuration
@EnableMethodSecurity // enables @PreAuthorize on controller methods
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService,
                                            UserRepository userRepository, AuthCookies authCookies,
                                            ApiErrorWriter errorWriter,
                                            @Value("${app.admin-token:}") String adminToken) throws Exception {
        // CSRF protection, because the login is a cookie the browser sends automatically.
        // Spring puts a random token in the XSRF-TOKEN cookie (readable by JavaScript); the frontend
        // must copy it into the X-XSRF-TOKEN header. Another website can't read our cookie, so it
        // can't send the header, so its forged requests are rejected.
        CookieCsrfTokenRepository csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));

        http
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable) // we have our own POST /api/auth/logout
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfRepository)
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        // The admin API uses a header token, not a cookie, so a forged request can't use it
                        .ignoringRequestMatchers("/api/platform/admin/**"))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, ex) ->
                                errorWriter.write(response, 401, "Please log in"))
                        .accessDeniedHandler((request, response, ex) -> errorWriter.write(response, 403,
                                ex instanceof CsrfException
                                        ? "Security token missing or expired. Please reload the page."
                                        : "You do not have permission to do this")))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/health", "/api/institute",
                                "/api/auth/csrf", "/api/platform/slug-available").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/logout",
                                "/api/platform/institutes").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(new JwtAuthFilter(jwtService, userRepository, authCookies, errorWriter),
                        UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new AdminTokenFilter(adminToken, errorWriter),
                        UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
