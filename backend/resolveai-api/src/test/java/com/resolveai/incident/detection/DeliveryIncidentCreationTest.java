package com.resolveai.incident.detection;

import com.resolveai.audit.*;
import com.resolveai.evidence.IncidentEvidenceRecorder;
import com.resolveai.identity.entity.RoleCode;
import com.resolveai.identity.service.CurrentRoleGuard;
import com.resolveai.identity.service.UserInfo;
import com.resolveai.incident.entity.*;
import com.resolveai.incident.repository.*;
import com.resolveai.procurement.assessment.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.*;
import org.springframework.transaction.support.*;

import java.math.BigDecimal;
import java.sql.Connection;
import java.time.Instant;
import java.util.*;

import static com.resolveai.identity.entity.RoleCode.*;
import static com.resolveai.incident.detection.DeliveryIncidentCreator.Status.*;
import static com.resolveai.procurement.assessment.ProcurementDiscrepancySource.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeliveryIncidentCreationTest {
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final CurrentRoleGuard roles = mock(CurrentRoleGuard.class);
    private final IncidentSourceLocks locks = mock(IncidentSourceLocks.class);
    private final ProcurementDiscrepancyDetectionService detector = mock(ProcurementDiscrepancyDetectionService.class);
    private final DeliverySourceValidator validator = mock(DeliverySourceValidator.class);
    private final DeliveryIncidentRepository incidents = mock(DeliveryIncidentRepository.class);
    private final BusinessCaseRepository cases = mock(BusinessCaseRepository.class);
    private final IncidentEvidenceRecorder evidence = mock(IncidentEvidenceRecorder.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final IncidentAuditLookup lookup = mock(IncidentAuditLookup.class);
    private final DeliveryIncidentCreator service = new DeliveryIncidentCreationService(manager,
            mock(JdbcTemplate.class), roles, locks, detector, validator, incidents, cases, evidence, audit, lookup);
    private final SimpleTransactionStatus tx = new SimpleTransactionStatus();
    private final BusinessCase parent = mock(BusinessCase.class);
    private final DeliveryIncident incident = mock(DeliveryIncident.class);
    private final DeliverySources sources = mock(DeliverySources.class);

    private static void login(RoleCode role, boolean active, String authority) {
        var user = new UserInfo(7L, "fixture", "Fixture", active, Set.of(role));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_" + authority))));
    }

    @BeforeEach
    void prepare() {
        login(PROCUREMENT_EXECUTIVE, true, "PROCUREMENT_EXECUTIVE");
        when(manager.getTransaction(any())).thenAnswer(call -> {
            TransactionSynchronizationManager.setActualTransactionActive(true);
            return tx;
        });
        when(parent.getBusinessCaseId()).thenReturn(10L);
        when(parent.getCreatedByUserId()).thenReturn(7L);
        when(parent.getStatus()).thenReturn(BusinessCaseStatus.OPEN);
        when(incident.getBusinessCase()).thenReturn(parent);
        when(incident.getDeliveryIncidentId()).thenReturn(20L);
        when(incident.getPurchaseOrderId()).thenReturn(1L);
        when(incident.getPoLineId()).thenReturn(2L);
        when(incident.getIncidentType()).thenReturn(DeliveryIncidentType.PARTIAL_DELIVERY);
        when(incident.getStatus()).thenReturn(DeliveryIncidentStatus.OPEN);
        when(cases.save(any())).thenReturn(parent);
        when(incidents.save(any())).thenReturn(incident);
        when(incidents.findByBusinessCaseId(10L)).thenReturn(List.of(incident));
        when(validator.validate(1, 2, 3, List.of(4L))).thenReturn(sources);
        when(audit.recordMandatory(any())).thenReturn(1L, 2L, 3L);
        assessment(700, 1000, Reliability.DETERMINATE, false);
    }

    private void assessment(int amount, int claim, Reliability status, boolean ambiguous) {
        var statement = new Statement(3, 1, null, BigDecimal.valueOf(claim), null);
        var empty = new History(List.of(), List.of(), Optional.empty());
        var claims = ambiguous ? new History(List.of(statement), List.of(Issue.INVALID_HISTORY), Optional.empty())
                : new History(List.of(statement), List.of(), Optional.of(statement));
        var line = new Line(2, 8, "EA", BigDecimal.valueOf(1000),
                status == Reliability.DETERMINATE ? Optional.of(BigDecimal.valueOf(amount)) : Optional.empty(),
                List.of(4L), claims, empty);
        var order = new Snapshot(1, false, status, List.of(), List.of(), List.of(line));
        when(detector.detect(1, 2L)).thenReturn(DeliveryDiscrepancyEvaluator.evaluate(order, 2L, Instant.EPOCH));
    }

    @AfterEach
    void resetContext() {
        TransactionSynchronizationManager.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void createsWithSharedAuditAttribution() {
        var result = service.create(1, 2);
        assertThat(result).isEqualTo(new DeliveryIncidentCreator.Result(CREATED, 10L, 20L));
        var commands = ArgumentCaptor.forClass(AuditEventCommand.class);
        verify(audit, times(3)).recordMandatory(commands.capture());
        assertThat(commands.getAllValues()).extracting(AuditEventCommand::action).containsExactly(
                AuditAction.BUSINESS_CASE_CREATED, AuditAction.DELIVERY_INCIDENT_CREATED,
                AuditAction.INCIDENT_EVIDENCE_CORRELATED);
        assertThat(commands.getAllValues()).allSatisfy(c -> {
            assertThat(c.actorUserId()).isEqualTo(7L);
            assertThat(c.actorType()).isEqualTo(AuditActorType.USER);
            assertThat(c.businessCaseId()).isEqualTo(10L);
            assertThat(c.correlationId()).isNotNull().isEqualTo(commands.getValue().correlationId());
        });
        verify(evidence).append(20, sources);
        verify(manager).commit(tx);
    }

    @ParameterizedTest
    @EnumSource(value = RoleCode.class, names = "PROCUREMENT_EXECUTIVE", mode = EnumSource.Mode.EXCLUDE)
    void unauthorizedRole(RoleCode role) {
        login(role, true, "PROCUREMENT_EXECUTIVE");
        denied();
    }

    private void denied() {
        assertThatThrownBy(() -> service.create(1, 2)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(cases, audit, evidence);
    }

    @Test void anonymous() { SecurityContextHolder.clearContext(); denied(); }
    @Test void inactive() { login(PROCUREMENT_EXECUTIVE, false, "PROCUREMENT_EXECUTIVE"); denied(); }
    @Test void missingAuthority() { login(PROCUREMENT_EXECUTIVE, true, "WAREHOUSE_MANAGER"); denied(); }

    @Test
    void spoofedPrincipal() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                7L, null, List.of(new SimpleGrantedAuthority("ROLE_PROCUREMENT_EXECUTIVE"))));
        denied();
    }

    @Test
    void revokedMembership() {
        doThrow(new AccessDeniedException("revoked")).when(roles).requireActiveRole(7, PROCUREMENT_EXECUTIVE);
        denied();
        verify(manager).rollback(tx);
    }

    @Test
    void priorWarehouseActorWithoutCurrentWarehouseRole() {
        when(locks.lock(1, 2)).thenReturn(Set.of(7L));
        denied();
    }

    @Test
    void inconsistentSimulation() {
        when(sources.simulated()).thenReturn(true);
        assertThatThrownBy(() -> service.create(1, 2)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(cases, audit, evidence);
    }

    @ParameterizedTest
    @CsvSource({"0,2","1,0","-1,2","1,-2"})
    void invalidIdentity(long order, long line) {
        assertThatThrownBy(() -> service.create(order, line)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(manager);
    }

    @Test
    void rejectsExistingSnapshot() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        assertThatThrownBy(() -> service.create(1, 2)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @CsvSource({"true,false,4","false,true,4","false,false,2","false,false,8"})
    void incompatibleConnection(boolean auto, boolean read, int level) {
        assertThatThrownBy(() -> DeliveryIncidentCreationService.verifyConnection(auto, read, level))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void physicalRepeatableRead() {
        DeliveryIncidentCreationService.verifyConnection(false, false, Connection.TRANSACTION_REPEATABLE_READ);
    }

    @Test
    void replayRequiresProvenance() {
        when(incidents.findByPurchaseOrderId(1L)).thenReturn(List.of(incident));
        assertThat(service.create(1, 2)).isEqualTo(new DeliveryIncidentCreator.Result(ALREADY_OPEN, 10L, 20L));
        verify(evidence).verify(20, sources);
        verify(lookup).requireCreation(10, 20, 7, 2);
        verifyNoInteractions(audit, cases);
        verify(incidents, never()).save(any());
        verify(evidence, never()).append(anyLong(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"multiple","resolved","wide","shared","audit","evidence"})
    void rejectUnsafeHistory(String reason) {
        when(incidents.findByPurchaseOrderId(1L)).thenReturn(List.of(incident));
        switch (reason) {
            case "multiple" -> when(incidents.findByPurchaseOrderId(1L)).thenReturn(List.of(incident, incident));
            case "resolved" -> when(incident.getStatus()).thenReturn(DeliveryIncidentStatus.RESOLVED);
            case "wide" -> when(incident.getPoLineId()).thenReturn(null);
            case "shared" -> when(incidents.findByBusinessCaseId(10L)).thenReturn(List.of(incident, incident));
            case "audit" -> doThrow(IllegalStateException.class).when(lookup).requireCreation(10, 20, 7, 2);
            case "evidence" -> doThrow(IllegalStateException.class).when(evidence).verify(20, sources);
        }
        assertThatThrownBy(() -> service.create(1, 2)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(audit, cases);
        verify(manager).rollback(tx);
    }

    @ParameterizedTest
    @CsvSource({"1000,1000,DETERMINATE,false,NO_SUPPORTED_DISCREPANCY",
            "1200,1000,DETERMINATE,false,NO_SUPPORTED_DISCREPANCY",
            "0,1000,DETERMINATE,false,NO_SUPPORTED_DISCREPANCY",
            "700,700,DETERMINATE,false,NO_SUPPORTED_DISCREPANCY",
            "700,1000,DETERMINATE,true,REVIEW_REQUIRED",
            "700,1000,REVIEW_REQUIRED,false,REVIEW_REQUIRED",
            "700,1000,INSUFFICIENT_EVIDENCE,false,INSUFFICIENT_EVIDENCE"})
    void noCreationOrHistoricalMutation(int amount, int claim, Reliability status, boolean ambiguous,
                                        DeliveryIncidentCreator.Status expected) {
        when(incidents.findByPurchaseOrderId(1L)).thenReturn(List.of(incident));
        assessment(amount, claim, status, ambiguous);
        assertThat(service.create(1, 2)).isEqualTo(new DeliveryIncidentCreator.Result(expected, null, null));
        verifyNoInteractions(cases, evidence, audit);
        verify(incidents, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"case","incident","evidence","first","second","third"})
    void failureRollsBackOwner(String stage) {
        var failure = new IllegalStateException("failure");
        switch (stage) {
            case "case" -> when(cases.save(any())).thenThrow(failure);
            case "incident" -> when(incidents.save(any())).thenThrow(failure);
            case "evidence" -> doThrow(failure).when(evidence).append(20, sources);
            case "first" -> when(audit.recordMandatory(any())).thenThrow(failure);
            case "second" -> when(audit.recordMandatory(any())).thenReturn(1L).thenThrow(failure);
            case "third" -> when(audit.recordMandatory(any())).thenReturn(1L, 2L).thenThrow(failure);
        }
        assertThatThrownBy(() -> service.create(1, 2)).isSameAs(failure);
        verify(manager).rollback(tx);
        verify(manager, never()).commit(tx);
    }
}
