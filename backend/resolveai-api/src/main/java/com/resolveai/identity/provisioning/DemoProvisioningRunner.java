package com.resolveai.identity.provisioning;

import jakarta.persistence.EntityManager;
import org.hibernate.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.resolveai.identity.provisioning.ProvisioningFailure.*;

@Component
@Profile("demo-provision")
@ConditionalOnProperty(name = "resolveai.demo.provisioning.enabled", havingValue = "true")
@ConditionalOnNotWebApplication
@Import(DemoUserProvisioningService.class)
class DemoProvisioningRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoProvisioningRunner.class);
    private final ConfigurableEnvironment environment;
    private final EntityManager em;
    private final TransactionTemplate transactions;
    private final DemoUserProvisioningService service;

    DemoProvisioningRunner(ConfigurableEnvironment environment, EntityManager em, PlatformTransactionManager manager,
            DemoUserProvisioningService service) {
        this.environment = environment;
        this.em = em;
        this.transactions = new TransactionTemplate(manager);
        this.service = service;
    }

    @Bean
    static BeanFactoryPostProcessor verifyDemoTarget(ConfigurableEnvironment environment) {
        return factory -> DemoDatabaseGuard.checkConfiguration(environment, System.getenv("DEMO_EXPECTED_DB_USERNAME"));
    }

    @Override
    public void run(ApplicationArguments args) {
        String expected = System.getenv("DEMO_EXPECTED_DB_USERNAME");
        DemoDatabaseGuard.checkConfiguration(environment, expected);
        DemoUserProvisioningService.Summary summary;
        try {
            summary = transactions.execute(status -> provisionOnVerifiedConnection(expected));
        } catch (RuntimeException error) {
            throw sanitize(error, TRANSACTION_FAILED);
        }
        log.info("Demo provisioning completed: {}", summary);
    }

    private DemoUserProvisioningService.Summary provisionOnVerifiedConnection(String expected) {
        try {
            em.unwrap(Session.class).doWork(connection -> DemoDatabaseGuard.checkConnection(connection, expected));
        } catch (RuntimeException error) {
            throw sanitize(error, DATABASE_IDENTITY_CHECK_FAILED);
        }
        try {
            return service.provision(System::getenv);
        } catch (RuntimeException error) {
            throw sanitize(error, PROVISIONING_OPERATION_FAILED);
        }
    }
}
