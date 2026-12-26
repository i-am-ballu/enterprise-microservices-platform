package com.resolveai.identity.service;

import com.resolveai.identity.entity.AppUser;
import jakarta.persistence.Column;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PasswordServiceTest {
    private final PasswordService service = new PasswordService(8, 20);
    private final String sample = UUID.randomUUID().toString().substring(0, 16);

    @Test
    void producesPrefixedCost12HashThatFitsMappedColumn() throws NoSuchFieldException {
        String hash = service.encode(sample);
        Column column = AppUser.class.getDeclaredField("passwordHash").getAnnotation(Column.class);
        assertEquals("password_hash", column.name());
        assertEquals(255, column.length());
        assertEquals(68, hash.length());
        assertTrue(hash.length() <= column.length());
        assertTrue(hash.matches("\\{bcrypt}\\$2[aby]\\$12\\$.{53}"));
        assertFalse(hash.contains(sample));
        assertTrue(service.matches(sample, hash));
        assertFalse(service.matches(sample + "x", hash));
    }

    @Test
    void generatesIndependentSalts() {
        String first = service.encode(sample);
        String second = service.encode(sample);
        assertFalse(first.equals(second));
        assertTrue(service.matches(sample, second));
    }

    @Test
    void preservesLeadingAndTrailingSpaces() {
        String hash = service.encode(" " + sample + " ");
        assertTrue(service.matches(" " + sample + " ", hash));
        assertFalse(service.matches(sample, hash));
    }

    @ParameterizedTest
    @ValueSource(ints = {7, 21})
    void verifiesOlderPasswordsOutsideCreationRange(int length) {
        String input = UUID.randomUUID().toString().substring(0, length);
        String stored = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(input);
        assertTrue(service.matches(input, stored));
        var error = assertThrows(IllegalArgumentException.class, () -> service.encode(input));
        assertFalse(error.getMessage().contains(input));
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 20})
    void acceptsBothCreationBoundaries(int length) {
        String input = UUID.randomUUID().toString().substring(0, length);
        assertTrue(service.matches(input, service.encode(input)));
    }

    @Test
    void countsUnicodeCodePointsForCreation() {
        String seven = "🌱".repeat(7);
        assertThrows(IllegalArgumentException.class, () -> service.validateNewPassword(seven));
        service.validateNewPassword(seven + "a");
        service.validateNewPassword(seven + "a".repeat(13));
        assertThrows(IllegalArgumentException.class, () -> service.validateNewPassword(seven + "a".repeat(14)));
    }

    @Test
    void neverTruncatesAtUtf8Boundary() {
        String limit = "🌱".repeat(18);
        String hash = service.encode(limit);
        assertTrue(service.matches(limit, hash));
        assertFalse(service.matches(limit + "a", hash));
        assertThrows(IllegalArgumentException.class, () -> service.encode(limit + "a"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"                ", "\t\n", "invalid-unicode-\uD800"})
    void rejectsInvalidRawInput(String input) {
        assertThrows(IllegalArgumentException.class, () -> service.encode(input));
        assertFalse(service.matches(input, "{bcrypt}" + new BCryptPasswordEncoder(4).encode(sample)));
    }

    @Test
    void rejectsMissingUnsupportedMalformedOrExcessiveCostHashes() {
        String bare = new BCryptPasswordEncoder(4).encode(sample);
        String stored = "{bcrypt}" + bare;
        for (String invalid : new String[]{null, "", " ", bare, "{noop}" + sample, "{unknown}" + bare,
                "{bcrypt}broken", stored.substring(0, 67), stored + " ", stored.replace("$04$", "$03$"),
                stored.replace("$04$", "$15$"), stored.substring(0, 67) + "!"}) {
            assertFalse(service.matches(sample, invalid));
        }
    }
}
