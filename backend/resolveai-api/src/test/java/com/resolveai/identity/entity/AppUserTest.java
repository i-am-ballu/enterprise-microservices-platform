package com.resolveai.identity.entity;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class AppUserTest {

    private static final String HASH_MARKER = "EXCLUSION_MARKER";
    private final AppUser user = new AppUser("probe", HASH_MARKER, "Test User", true);

    @Test
    void jsonOmitsPasswordHashAndItsValue() {
        var mapper = new JsonMapper();
        var json = mapper.writeValueAsString(user);
        var fields = mapper.readTree(json);

        assertEquals("probe", fields.path("username").asString());
        assertFalse(fields.has("passwordHash"));
        assertFalse(fields.has("password_hash"));
        assertFalse(json.contains(HASH_MARKER));
    }

    @Test
    void toStringOmitsPasswordHash() {
        assertFalse(user.toString().contains(HASH_MARKER));
    }
}
