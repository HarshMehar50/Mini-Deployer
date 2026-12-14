package org.example.minis3deployer.auth;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

import java.io.IOException;

/**
 * Protects /api/** only: deployed sites (subdomains, /sites, /preview) are public by design.
 * The dashboard logs in with a session cookie; scripts send an API token.
 */
@Configuration
public class SecurityConfig {

    /** How the user authenticated. API tokens cannot manage tokens, so a leaked one cannot mint replacements. */
    static final String SESSION = "SESSION";
    static final String TOKEN = "TOKEN";

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, ApiTokenService tokens,
                                    SecurityContextRepository contexts) throws Exception {
        AuthenticationEntryPoint entryPoint = (req, res, e) -> writeProblem(res, HttpStatus.UNAUTHORIZED,
                e instanceof BadCredentialsException ? e.getMessage() : "Log in or send an API token");
        return http
                .securityMatcher("/api/**")
                // Rejects requests from any origin not listed in deployer.cors.allowed-origins with a 403.
                // Browsers always send Origin on cross-origin writes, so together with the SameSite cookie this
                // is also the CSRF defence, including against deployed sites on sibling subdomains.
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .securityContext(c -> c.securityContextRepository(contexts))
                .addFilterBefore(new ApiTokenFilter(tokens, entryPoint), AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/health", "/api/auth/**").permitAll()
                        .requestMatchers("/api/tokens", "/api/tokens/**").hasRole(SESSION)
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler((req, res, ex) -> writeProblem(res, HttpStatus.FORBIDDEN,
                                "API tokens cannot be used for this. Log in to the dashboard instead.")))
                .build();
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    public static SecurityContext sessionContext(AuthUser user) {
        return contextFor(user, SESSION);
    }

    static SecurityContext contextFor(AuthUser user, String method) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user, null, AuthorityUtils.createAuthorityList("ROLE_" + method)));
        return context;
    }

    /** Same shape as the errors from GlobalExceptionHandler. Details are fixed strings, so need no escaping. */
    private static void writeProblem(HttpServletResponse res, HttpStatus status, String detail) throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        if (status == HttpStatus.UNAUTHORIZED) {
            res.setHeader("WWW-Authenticate", "Bearer");
        }
        res.getWriter().write("{\"title\":\"%s\",\"status\":%d,\"detail\":\"%s\"}"
                .formatted(status.getReasonPhrase(), status.value(), detail));
    }
}
