package com.resolveai.identity.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.support.ResourcePropertySource;

import java.io.IOException;

import static org.assertj.core.api.Assertions.*;

class PasswordPolicyConfigurationTest {
    private final ApplicationContextRunner runner;

    PasswordPolicyConfigurationTest() throws IOException {
        var properties = new ResourcePropertySource("classpath:application.properties");
        runner = new ApplicationContextRunner()
                .withUserConfiguration(PasswordService.class)
                .withInitializer(context -> context.getEnvironment().getPropertySources().addLast(properties));
    }

    @Test
    void sharedPropertiesSetBothBoundaries() {
        runner.run(context -> {
            var service = context.getBean(PasswordService.class);
            service.validateNewPassword("x".repeat(8));
            service.validateNewPassword("x".repeat(20));
            assertThatIllegalArgumentException().isThrownBy(() -> service.validateNewPassword("x".repeat(7)));
            assertThatIllegalArgumentException().isThrownBy(() -> service.validateNewPassword("x".repeat(21)));
        });
    }

    @Test
    void supportsEqualConfiguredBounds() {
        configured(10, 10).run(context -> {
            var service = context.getBean(PasswordService.class);
            service.validateNewPassword("x".repeat(10));
            assertThatIllegalArgumentException().isThrownBy(() -> service.validateNewPassword("x".repeat(9)));
            assertThatIllegalArgumentException().isThrownBy(() -> service.validateNewPassword("x".repeat(11)));
        });
    }

    @ParameterizedTest
    @CsvSource({"0,20", "-1,20", "8,7", "73,73"})
    void invalidPolicyFailsStartup(int min, int max) {
        configured(min, max).run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseInstanceOf(IllegalArgumentException.class)
                .hasStackTraceContaining("Password minimum must be positive"));
    }

    private ApplicationContextRunner configured(int min, int max) {
        return runner.withPropertyValues("resolveai.security.password.min-length=" + min,
                "resolveai.security.password.max-length=" + max);
    }
}
