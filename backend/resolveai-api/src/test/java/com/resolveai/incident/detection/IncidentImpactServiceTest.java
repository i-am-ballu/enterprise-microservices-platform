package com.resolveai.incident.detection;

import com.resolveai.identity.service.IdentityService;
import com.resolveai.identity.service.UserInfo;
import com.resolveai.incident.repository.DeliveryIncidentRepository;
import org.junit.jupiter.api.*;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;
import java.util.List;
import java.util.Set;

import static com.resolveai.identity.entity.RoleCode.PROCUREMENT_EXECUTIVE;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class IncidentImpactServiceTest {
    private final IdentityService identity = mock(IdentityService.class);
    private final DeliveryIncidentRepository incidents = mock(DeliveryIncidentRepository.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final Connection connection = mock(Connection.class);
    private final IncidentImpactService service = new IncidentImpactService(identity, incidents,
            null, null, null, null, null, jdbc);

    @BeforeEach
    void setup() throws Exception {
        var principal = new UserInfo(7L, "fixture", "Fixture", true, Set.of(PROCUREMENT_EXECUTIVE));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_PROCUREMENT_EXECUTIVE"))));
        TransactionSynchronizationManager.setActualTransactionActive(true);
        when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_REPEATABLE_READ);
        when(jdbc.execute(any(ConnectionCallback.class))).thenAnswer(call ->
                call.getArgument(0, ConnectionCallback.class).doInConnection(connection));
    }

    @AfterEach
    void cleanup() {
        TransactionSynchronizationManager.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void anonymousAccessFailsBeforeReading() {
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> service.assess(9)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(jdbc, identity, incidents);
    }

    @Test
    void revokedAssignmentFailsBeforeIncidentLookup() {
        when(identity.getRoleCodes(7L)).thenReturn(Set.of());
        assertThatThrownBy(() -> service.assess(9)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(incidents);
    }

    @Test
    void missingTransactionCannotProduceImpact() {
        TransactionSynchronizationManager.clear();
        assertThatIllegalStateException().isThrownBy(() -> service.assess(9)).withMessage("Missing impact transaction");
        verifyNoInteractions(jdbc, identity, incidents);
    }

    @Test
    void autoCommitCannotProduceImpact() throws Exception {
        when(connection.getAutoCommit()).thenReturn(true);
        assertThatIllegalStateException().isThrownBy(() -> service.assess(9)).withMessage("Repeatable read required");
        verifyNoInteractions(identity, incidents);
    }

    @Test
    void lookupFailureIsNotAnUnknownAssessment() {
        when(identity.getRoleCodes(7L)).thenReturn(Set.of(PROCUREMENT_EXECUTIVE));
        var failure = new DataAccessResourceFailureException("Unavailable");
        when(incidents.findById(9L)).thenThrow(failure);
        assertThatThrownBy(() -> service.assess(9)).isSameAs(failure);
    }
}
