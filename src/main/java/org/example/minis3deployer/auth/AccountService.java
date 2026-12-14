package org.example.minis3deployer.auth;

import org.example.minis3deployer.config.DeployerProperties;
import org.example.minis3deployer.domain.User;
import org.example.minis3deployer.exception.ApiException;
import org.example.minis3deployer.repository.ProjectRepository;
import org.example.minis3deployer.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);
    /** BCrypt ignores everything past this many bytes. */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final ProjectRepository projects;
    private final PasswordEncoder passwords;
    private final LoginThrottle throttle;
    private final TransactionTemplate transactions;
    private final boolean allowRegistration;
    private final String dummyHash;

    public AccountService(UserRepository users, ProjectRepository projects, PasswordEncoder passwords,
                          LoginThrottle throttle, PlatformTransactionManager transactionManager,
                          DeployerProperties properties) {
        this.users = users;
        this.projects = projects;
        this.passwords = passwords;
        this.throttle = throttle;
        this.transactions = new TransactionTemplate(transactionManager);
        this.allowRegistration = properties.auth().allowRegistration();
        this.dummyHash = passwords.encode("no such user");
    }

    /** True until the first account exists. */
    public boolean isFirstRun() {
        return users.count() == 0;
    }

    public boolean isRegistrationOpen() {
        return allowRegistration || isFirstRun();
    }

    /**
     * The first account can always be created and takes over projects made before accounts existed.
     * Synchronized around the transaction so that two simultaneous sign-ups cannot both be "first".
     */
    public synchronized AuthUser register(String rawUsername, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw ApiException.badRequest("password: must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
        String username = normalize(rawUsername);
        return transactions.execute(tx -> {
            boolean first = isFirstRun();
            if (!first && !allowRegistration) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Registration is closed on this server");
            }
            if (users.existsByUsername(username)) {
                throw ApiException.conflict("Username '" + username + "' is already taken");
            }
            User user = users.saveAndFlush(new User(username, passwords.encode(password)));
            if (first) {
                int adopted = projects.assignUnowned(user.getId());
                log.info("Created first account '{}', now owner of {} existing projects", username, adopted);
            }
            return AuthUser.of(user);
        });
    }

    public AuthUser authenticate(String rawUsername, String password, String address) {
        String username = normalize(rawUsername);
        if (throttle.isBlocked(address, username)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many failed attempts. Try again in 15 minutes.");
        }
        User user = users.findByUsername(username).orElse(null);
        // Always check a hash, so response time does not reveal which usernames exist.
        boolean matches = passwords.matches(password, user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !matches) {
            throttle.failed(address, username);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Wrong username or password");
        }
        throttle.succeeded(address, username);
        return AuthUser.of(user);
    }

    private static String normalize(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }
}
