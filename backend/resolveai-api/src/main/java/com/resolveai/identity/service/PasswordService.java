package com.resolveai.identity.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public final class PasswordService {
    private static final int MAX_BYTES = 72;
    private static final int COST = 12;

    // Allow BCrypt revisions a/b/y and costs 04–14. Bound work before invoking BCrypt.
    // The final salt and checksum characters have restricted Base64 padding bits.
    private static final Pattern STORED_HASH = Pattern.compile(
            "\\{bcrypt}\\$2[aby]\\$(?:0[4-9]|1[0-4])\\$[./A-Za-z0-9]{21}[.Oeu][./A-Za-z0-9]{30}[.CGKOSWaeimquy26]");

    private final PasswordEncoder encoder = new DelegatingPasswordEncoder(
            "bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(COST)));

    private final int minLength;
    private final int maxLength;

    public PasswordService(@Value("${resolveai.security.password.min-length}") int minLength,
                           @Value("${resolveai.security.password.max-length}") int maxLength) {
        if (minLength <= 0 || minLength > MAX_BYTES || maxLength < minLength) {
            throw new IllegalArgumentException("Password minimum must be positive and achievable within "
                    + MAX_BYTES + " bytes, and maximum must be at least the minimum");
        }
        this.minLength = minLength;
        this.maxLength = maxLength;
    }

    /** Returns a storage-only value. Never include it in logs or responses. */
    public String encode(String rawPassword) {
        validateNewPassword(rawPassword);
        return encoder.encode(rawPassword);
    }

    /** Shared by creation and password changes. Existing hashes only require BCrypt-safe input. */
    public void validateNewPassword(String rawPassword) {
        if (!isSupported(rawPassword)) {
            throw new IllegalArgumentException("Password must be nonblank and valid UTF-8 within " + MAX_BYTES + " bytes");
        }
        int length = rawPassword.codePointCount(0, rawPassword.length());
        if (length < minLength || length > maxLength) {
            throw new IllegalArgumentException("Password must contain " + minLength + " to " + maxLength
                    + " Unicode code points");
        }
    }

    // Use the same algorithm and cost for unsuccessful account lookups, regardless of creation policy.
    String timingHash() {
        return encoder.encode(java.util.UUID.randomUUID().toString());
    }

    boolean supportsHash(String storedHash) {
        return storedHash != null && STORED_HASH.matcher(storedHash).matches();
    }

    public boolean matches(String rawPassword, String storedHash) {
        if (!isSupported(rawPassword) || !supportsHash(storedHash)) {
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
