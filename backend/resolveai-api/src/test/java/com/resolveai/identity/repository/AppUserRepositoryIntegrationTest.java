package com.resolveai.identity.repository;

import com.resolveai.identity.entity.AppUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppUserRepositoryIntegrationTest extends IamRepositoryTestSupport {

    @Autowired
    AppUserRepository users;

    @Test
    void savesAndReloadsByGeneratedIdAndUsername() {
        var user = newUser(true);
        assertThat(user.getUserId()).isNull();
        assertThat(users.existsByUsername(user.getUsername())).isFalse();
        var saved = users.save(user);
        flushAndClear();

        assertThat(saved.getUserId()).isPositive();
        var loaded = users.findById(saved.getUserId()).orElseThrow();
        assertThat(loaded.getUsername()).isEqualTo(saved.getUsername());
        assertThat(loaded.getDisplayName()).isEqualTo(saved.getDisplayName());
        assertThat(users.existsByUsername(saved.getUsername())).isTrue();
        assertThat(users.findByUsername(saved.getUsername())).map(AppUser::getUserId)
                .contains(saved.getUserId());
        assertThat(users.findByUsernameAndActiveTrue(saved.getUsername())).map(AppUser::getUserId)
                .contains(saved.getUserId());
    }

    @Test
    void activeLookupExcludesInactiveAccountsOnly() {
        var user = users.save(newUser(false));
        flushAndClear();

        assertThat(users.findByUsername(user.getUsername()).orElseThrow().isActive()).isFalse();
        assertThat(users.findByUsernameAndActiveTrue(user.getUsername())).isEmpty();
    }

    @Test
    void mysqlGeneratesMillisecondTimestampsInUtcSession() {
        assertThat(jdbc.queryForObject("select @@session.time_zone", String.class)).isEqualTo("+00:00");
        var user = users.save(newUser(true));
        flushAndClear();

        var loaded = users.findById(user.getUserId()).orElseThrow();
        assertThat(loaded.getCreatedAt()).isNotNull().isEqualTo(user.getCreatedAt());
        assertThat(loaded.getUpdatedAt()).isEqualTo(loaded.getCreatedAt()).isEqualTo(user.getUpdatedAt());
        assertThat(loaded.getCreatedAt().getNano() % 1_000_000).isZero();
    }

    @Test
    void rejectsDuplicateUsername() {
        var original = users.save(newUser(true));
        flushAndClear();
        var duplicate = new AppUser(original.getUsername(), java.util.UUID.randomUUID().toString(),
                "Duplicate fixture", false);

        // IDENTITY requires an immediate INSERT to obtain the generated key.
        assertThatThrownBy(() -> users.save(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasStackTraceContaining("uq_app_user_username");
    }
}
