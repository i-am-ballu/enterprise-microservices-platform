package com.resolveai.identity.service;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public final class PasswordService {
    private static final int MIN_CODE_POINTS = 15;
    private static final int MAX_BYTES = 72;
    private static final int COST = 12;

    // Allow BCrypt revisions a/b/y and costs 04–14. Bound work before invoking BCrypt.
    // The final salt and checksum characters have restricted Base64 padding bits.
    private static final Pattern STORED_HASH = Pattern.compile(
            "\\{bcrypt}\\$2[aby]\\$(?:0[4-9]|1[0-4])\\$[./A-Za-z0-9]{21}[.Oeu][./A-Za-z0-9]{30}[.CGKOSWaeimquy26]");

    private final PasswordEncoder encoder = new DelegatingPasswordEncoder(
            "bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(COST)));

    /** Returns a storage-only value. Never include it in logs or responses. */
    public String encode(String rawPassword) {
        if (!isSupported(rawPassword) || rawPassword.codePointCount(0, rawPassword.length()) < MIN_CODE_POINTS) {
            throw new IllegalArgumentException("Password must be nonblank, valid UTF-8, at least 15 characters and at most 72 bytes");
        }
        return encoder.encode(rawPassword);
    }

    public boolean matches(String rawPassword, String storedHash) {
        if (!isSupported(rawPassword) || storedHash == null || !STORED_HASH.matcher(storedHash).matches()) {
            return false;
        }
        try {
            return encoder.matches(rawPassword, storedHash);
        } catch (IllegalArgumentException ignored) {
            // Encoder diagnostics may contain stored input.
            return false;
        }
    }

    private static boolean isSupported(String raw) {
        return raw != null && raw.length() <= MAX_BYTES && !raw.isBlank()
                && StandardCharsets.UTF_8.newEncoder().canEncode(raw)
                && raw.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }
}
