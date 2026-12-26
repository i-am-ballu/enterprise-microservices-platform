package com.resolveai.identity.entity;

import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class UserRoleIdTest {

    @Test
    void equalKeysHaveTheSameHashAndDeduplicateInASet() {
        var first = new UserRoleId(1000L, 2000L);
        var second = new UserRoleId(1000L, 2000L);

        assertEquals(first, second);
        assertEquals(second, first);
        assertEquals(first.hashCode(), second.hashCode());

        var keys = new HashSet<UserRoleId>();
        keys.add(first);
        assertFalse(keys.add(second));
    }

    @Test
    void bothIdentifiersParticipateInEquality() {
        var key = new UserRoleId(1L, 2L);

        assertNotEquals(key, new UserRoleId(3L, 2L));
        assertNotEquals(key, new UserRoleId(1L, 3L));
        assertNotEquals(key, null);
        assertNotEquals(key, 1L);
    }
}
