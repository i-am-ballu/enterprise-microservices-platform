package com.resolveai.identity.auth;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class LoginLimiterTest {
    @Test
    void boundsDistinctClientsAndResetsEachMinute() {
        var clock = mock(Clock.class);
        when(clock.instant()).thenReturn(Instant.EPOCH);
        var limiter = new LoginLimiter(clock);
        for (int i = 0; i < 100; i++) {
            assertThat(limiter.allow("client-" + i)).isTrue();
        }
        assertThat(limiter.allow("additional")).isFalse();
        when(clock.instant()).thenReturn(Instant.EPOCH.plusSeconds(60));
        assertThat(limiter.allow("additional")).isTrue();
    }
}
