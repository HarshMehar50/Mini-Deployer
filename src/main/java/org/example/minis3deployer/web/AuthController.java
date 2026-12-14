package org.example.minis3deployer.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.example.minis3deployer.auth.AccountService;
import org.example.minis3deployer.auth.AuthUser;
import org.example.minis3deployer.auth.CurrentUser;
import org.example.minis3deployer.auth.SecurityConfig;
import org.example.minis3deployer.web.dto.Dtos.AuthStatusResponse;
import org.example.minis3deployer.web.dto.Dtos.LoginRequest;
import org.example.minis3deployer.web.dto.Dtos.RegisterRequest;
import org.example.minis3deployer.web.dto.Dtos.UserResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AccountService accounts;
    private final SecurityContextRepository contexts;

    public AuthController(AccountService accounts, SecurityContextRepository contexts) {
        this.accounts = accounts;
        this.contexts = contexts;
    }

    /** Public: tells the dashboard whether to show the app, the login form or first-time setup. */
    @GetMapping("/status")
    public AuthStatusResponse status() {
        UserResponse user = CurrentUser.get().map(AuthController::toResponse).orElse(null);
        return new AuthStatusResponse(user, accounts.isFirstRun(), accounts.isRegistrationOpen());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@Valid @RequestBody RegisterRequest body,
                                 HttpServletRequest req, HttpServletResponse res) {
        return startSession(accounts.register(body.username(), body.password()), req, res);
    }

    @PostMapping("/login")
    public UserResponse login(@Valid @RequestBody LoginRequest body,
                              HttpServletRequest req, HttpServletResponse res) {
        return startSession(accounts.authenticate(body.username(), body.password(), req.getRemoteAddr()), req, res);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest req) {
        endSession(req);
        SecurityContextHolder.clearContext();
    }

    /** Always a brand new session, so one planted before login (session fixation) is worthless. */
    private UserResponse startSession(AuthUser user, HttpServletRequest req, HttpServletResponse res) {
        endSession(req);
        contexts.saveContext(SecurityConfig.sessionContext(user), req, res);
        return toResponse(user);
    }

    private static void endSession(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    private static UserResponse toResponse(AuthUser user) {
        return new UserResponse(user.id(), user.username());
    }
}
