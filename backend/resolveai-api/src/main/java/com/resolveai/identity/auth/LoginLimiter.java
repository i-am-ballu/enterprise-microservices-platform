package com.resolveai.identity.auth;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

/** Fixed one-minute window. The global cap also bounds the number of stored addresses. */
final class LoginLimiter {
    private static final int PER_ADDRESS = 10;
    private static final int TOTAL = 100;
    private final Clock clock;
    private final Map<String, Integer> attempts = new HashMap<>();
    private long window;
    private int count;

    LoginLimiter(Clock clock) {
        this.clock = clock;
    }

    synchronized boolean allow(String address) {
        long minute = clock.instant().getEpochSecond() / 60;
        if (minute != window) {
            window = minute;
            attempts.clear();
            count = 0;
        }
        int used = attempts.getOrDefault(address, 0);
        if (count >= TOTAL || used >= PER_ADDRESS) {
            return false;
        }
        attempts.put(address, used + 1);
        count++;
        return true;
    }
}
