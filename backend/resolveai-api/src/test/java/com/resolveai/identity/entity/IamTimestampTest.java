package com.resolveai.identity.entity;

import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.type.BasicType;
import org.hibernate.type.descriptor.WrapperOptions;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.time.ZoneId;
import java.util.TimeZone;

import org.assertj.core.api.SoftAssertions;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Isolated
class IamTimestampTest {

    @ParameterizedTest
    @ValueSource(strings = {"UTC", "Asia/Kolkata"})
    void extractsDatetimeFieldsDirectly(String zone) throws Exception {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of(zone)));
            verifyMappings();
        } finally {
            TimeZone.setDefault(original);
        }
    }

    private void verifyMappings() throws Exception {
        // Build the actual entity mappings offline. Only the JDBC result row is simulated.
        try (var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .applySetting("hibernate.dialect", MySQLDialect.class.getName())
                .applySetting("hibernate.jdbc.time_zone", "UTC")
                .build()) {
            var metadata = new MetadataSources(registry)
                    .addAnnotatedClass(AppUser.class).addAnnotatedClass(Role.class)
                    .addAnnotatedClass(UserRole.class).buildMetadata();
            var options = mock(WrapperOptions.class);
            when(options.getJdbcTimeZone()).thenReturn(TimeZone.getTimeZone("UTC"));
            var row = mock(ResultSet.class);
            var stored = LocalDateTime.parse("2026-12-27T12:36:36.418");
            when(row.getObject(1, LocalDateTime.class)).thenReturn(stored);
            // Model the legacy getTimestamp(Calendar) path as well as direct JDBC 4.2 reads.
            when(row.getTimestamp(eq(1), any(Calendar.class))).thenReturn(
                    Timestamp.from(stored.toInstant(ZoneOffset.UTC)));

            var checks = new SoftAssertions();
            for (Class<?> entity : new Class<?>[]{AppUser.class, UserRole.class}) {
                var binding = metadata.getEntityBinding(entity.getName());
                String[] fields = entity == AppUser.class
                        ? new String[]{"createdAt", "updatedAt"} : new String[]{"assignedAt"};
                for (String field : fields) {
                    var type = (BasicType<?>) binding.getProperty(field).getType();
                    Object value = type.getJdbcValueExtractor().extract(row, 1, options);
                    checks.assertThat(value).as("%s.%s", entity.getSimpleName(), field).isEqualTo(stored);
                }
            }
            checks.assertAll();
        }
    }
}
