package com.resolveai.evidence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import static com.resolveai.evidence.EvidenceRole.*;
import static com.resolveai.evidence.EvidenceSourceType.*;
import static com.resolveai.evidence.EvidenceValidityState.*;
import static org.assertj.core.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import static org.mockito.Mockito.*;

class EvidenceReferenceRepositoryTest {
    private final EntityManager em = mock(EntityManager.class);
    private final EvidenceReferenceRepository repository = new EvidenceReferenceRepository(em);

    @ParameterizedTest
    @CsvSource({"-1,1", "0,0", "0,101", "2147483647,2", "21474836,100"})
    void invalidPage(int page, int size) {
        assertThatIllegalArgumentException().isThrownBy(() -> repository.findByIncidentId(1L, page, size));
        verifyNoInteractions(em);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void invalidLookup(Long id) {
        assertThatIllegalArgumentException().isThrownBy(() -> repository.findById(id));
        assertThatIllegalArgumentException().isThrownBy(() -> repository.findByIncidentId(id, 0, 1));
        verifyNoInteractions(em);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0999-01-01T00:00", "+10000-01-01T00:00", "2026-01-01T00:00:00.000001"})
    void invalidCutoff(LocalDateTime cutoff) {
        assertThatIllegalArgumentException().isThrownBy(() ->
                repository.findByIncidentIdObservedThrough(1L, cutoff, 0, 1));
        verifyNoInteractions(em);
    }

    @Test
    void invalidSourceQuery() {
        assertThatIllegalArgumentException().isThrownBy(() -> repository.findBySource(null, "1", 1L, 0, 1));
        assertThatIllegalArgumentException().isThrownBy(() -> repository.findBySource(PURCHASE_ORDER, "01", 1L, 0, 1));
        verifyNoInteractions(em);
    }

    @Test
    void rejectsNullAndPersisted() {
        var existing = mock(EvidenceReference.class);
        when(existing.id()).thenReturn(1L);
        assertThatIllegalArgumentException().isThrownBy(() -> repository.append(null));
        assertThatIllegalArgumentException().isThrownBy(() -> repository.append(existing));
        verifyNoInteractions(em);
    }
}
