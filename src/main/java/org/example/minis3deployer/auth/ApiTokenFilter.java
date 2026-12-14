package org.example.minis3deployer.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Authenticates "Authorization: Bearer ms3_...". The result applies to this request only; no session is created.
 * Deliberately not a @Component: Spring Boot would then also register it outside the security filter chain.
 */
class ApiTokenFilter extends OncePerRequestFilter {

    private static final String SCHEME = "Bearer ";

    private final ApiTokenService tokens;
    private final AuthenticationEntryPoint entryPoint;

    ApiTokenFilter(ApiTokenService tokens, AuthenticationEntryPoint entryPoint) {
        this.tokens = tokens;
        this.entryPoint = entryPoint;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, SCHEME, 0, SCHEME.length())) {
            chain.doFilter(request, response);
            return;
        }
        Optional<AuthUser> user = tokens.authenticate(header.substring(SCHEME.length()).trim());
        if (user.isEmpty()) {
            entryPoint.commence(request, response, new BadCredentialsException("Invalid, revoked or expired API token"));
            return;
        }
        SecurityContextHolder.setContext(SecurityConfig.contextFor(user.get(), SecurityConfig.TOKEN));
        chain.doFilter(request, response);
    }
}
