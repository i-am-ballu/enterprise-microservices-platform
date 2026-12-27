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
        String createdSql = "SELECT CAST(created_at AS CHAR) FROM app_user WHERE user_id = ?";
        String updatedSql = "SELECT CAST(updated_at AS CHAR) FROM app_user WHERE user_id = ?";
        Long id = user.getUserId();
        assertStoredTimestamp(loaded.getCreatedAt(), createdSql, id);
        assertStoredTimestamp(loaded.getUpdatedAt(), updatedSql, id);

        // Backdate only this rollback fixture so a same-millisecond update is observable.
        jdbc.update("UPDATE app_user SET updated_at = created_at - INTERVAL 1 SECOND WHERE user_id = ?", id);
        assertStoredTimestamp(user.getCreatedAt().minusSeconds(1), updatedSql, id);
        jdbc.update("UPDATE app_user SET display_name = ? WHERE user_id = ?", "Updated fixture", id);
        em.refresh(loaded);
        assertThat(loaded.getCreatedAt()).isEqualTo(user.getCreatedAt());
        assertThat(loaded.getUpdatedAt()).isAfterOrEqualTo(user.getCreatedAt());
        assertStoredTimestamp(loaded.getUpdatedAt(), updatedSql, id);
        flushAndClear();
        var reloaded = users.findById(id).orElseThrow();
        assertThat(reloaded.getUpdatedAt()).isEqualTo(loaded.getUpdatedAt());
        assertThat(reloaded.getCreatedAt()).isEqualTo(user.getCreatedAt());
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
