package org.example.minis3deployer.auth;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Slows down password guessing: after too many failures, an address is blocked from that account for a while.
 * Keyed by address and username together, so a stranger cannot lock the real user out. In memory only.
 */
@Component
public class LoginThrottle {

    static final int MAX_FAILURES = 10;
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final int MAX_ENTRIES = 10_000;

    private record Failures(int count, Instant since) {
        boolean expired() {
            return since.plus(WINDOW).isBefore(Instant.now());
        }
    }

    private final Map<String, Failures> failures = new ConcurrentHashMap<>();

    boolean isBlocked(String address, String username) {
        Failures f = failures.get(key(address, username));
        return f != null && !f.expired() && f.count() >= MAX_FAILURES;
    }

    void failed(String address, String username) {
        if (failures.size() >= MAX_ENTRIES) {
            failures.values().removeIf(Failures::expired);
        }
        failures.compute(key(address, username), (k, f) ->
                f == null || f.expired() ? new Failures(1, Instant.now()) : new Failures(f.count() + 1, f.since()));
    }

    void succeeded(String address, String username) {
        failures.remove(key(address, username));
    }

    private static String key(String address, String username) {
        return address + "|" + username;
    }
}
