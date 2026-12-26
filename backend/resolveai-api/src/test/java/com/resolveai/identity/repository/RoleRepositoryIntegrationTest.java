package com.resolveai.identity.repository;

import com.resolveai.identity.entity.Role;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static com.resolveai.identity.entity.RoleCode.*;
import static org.assertj.core.api.Assertions.assertThat;

class RoleRepositoryIntegrationTest extends IamRepositoryTestSupport {

    @Autowired
    RoleRepository roles;

    @Test
    void v2SeedsPermanentBusinessRoles(@Autowired Flyway flyway) {
        assertThat(flyway.info().applied()).anySatisfy(migration -> {
            assertThat(migration.getScript()).isEqualTo("V2__seed_business_roles.sql");
            assertThat(migration.getState()).isEqualTo(MigrationState.SUCCESS);
        });

        var catalog = roles.findAll();
        assertThat(catalog).extracting(Role::getRoleCode)
                .containsExactlyInAnyOrder(PROCUREMENT_EXECUTIVE, WAREHOUSE_MANAGER, AUTHORIZED_FINANCE_USER);
        assertThat(catalog).allSatisfy(role -> {
            assertThat(role.getRoleId()).isPositive();
            assertThat(role.getDescription()).isNotBlank().isNotEqualTo(role.getRoleCode().name());
        });
    }

    @Test
    void findsRoleByIdAndCode() {
        var id = role(WAREHOUSE_MANAGER).getRoleId();
        flushAndClear();

        assertThat(roles.findById(id)).map(Role::getRoleCode).contains(WAREHOUSE_MANAGER);
        assertThat(roles.findByRoleCode(WAREHOUSE_MANAGER)).map(Role::getRoleId).contains(id);
        assertThat(roles.existsByRoleCode(WAREHOUSE_MANAGER)).isTrue();
    }

    @Test
    void listsExactlyTheApprovedHumanRoles() {
        role(PROCUREMENT_EXECUTIVE);
        role(WAREHOUSE_MANAGER);
        role(AUTHORIZED_FINANCE_USER);
        flushAndClear();

        assertThat(roles.findAll()).extracting(Role::getRoleCode)
                .containsExactlyInAnyOrder(PROCUREMENT_EXECUTIVE, WAREHOUSE_MANAGER, AUTHORIZED_FINANCE_USER);
    }

    @Test
    void mapsVarcharTextToRoleCode() {
        var id = role(AUTHORIZED_FINANCE_USER).getRoleId();
        flushAndClear();

        assertThat(jdbc.queryForObject("""
                select data_type from information_schema.columns
                where table_schema = database() and table_name = 'role' and column_name = 'role_code'
                """, String.class)).isEqualToIgnoringCase("varchar");
        assertThat(jdbc.queryForObject("select role_code from `role` where role_id = ?", String.class, id))
                .isEqualTo(AUTHORIZED_FINANCE_USER.name());
        assertThat(roles.findById(id)).map(Role::getRoleCode).contains(AUTHORIZED_FINANCE_USER);
    }
}
