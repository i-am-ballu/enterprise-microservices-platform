package com.resolveai.evidence;

import com.resolveai.procurement.assessment.DeliverySources;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;

import static com.resolveai.evidence.EvidenceSourceType.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class IncidentEvidenceRecorderTest {
    private final DeliverySources sources = mock(DeliverySources.class);
    private final EvidenceReferenceRepository repository = mock(EvidenceReferenceRepository.class);
    private final IncidentEvidenceRecorder recorder = new IncidentEvidenceRecorder(repository);
    private final List<EvidenceReference> rows = new ArrayList<>();

    @BeforeEach
    void prepare() {
        when(sources.order()).thenReturn(1L);
        when(sources.line()).thenReturn(2L);
        when(sources.claim()).thenReturn(3L);
        when(sources.containsClaim(3)).thenReturn(true);
        when(sources.contributors()).thenReturn(Set.of(6L, 7L, 8L));
        when(sources.receipts(Set.of(6L, 7L, 8L))).thenReturn(Map.of(8L, 5L, 6L, 4L, 7L, 4L));
        when(repository.append(any())).thenAnswer(call -> {
            rows.add(call.getArgument(0));
            return (long) rows.size();
        });
        when(repository.findByIncidentId(10L, 0, 100)).thenReturn(rows);
        recorder.append(10L, sources);
    }

    @Test
    void stableOrderAndDistinctDocumentLinks() {
        assertThat(rows).extracting(EvidenceReference::sourceType).containsExactly(PURCHASE_ORDER,
                PURCHASE_ORDER_LINE, SUPPLIER_CONFIRMATION, GOODS_RECEIPT_NOTE, GOODS_RECEIPT_NOTE,
                GOODS_RECEIPT_LINE, GOODS_RECEIPT_LINE, GOODS_RECEIPT_LINE);
        assertThat(rows).extracting(EvidenceReference::sourceRecordId)
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8");
        assertThat(rows.get(2).role()).isEqualTo(EvidenceRole.SUPPLIER_DELIVERY_CLAIM);
        assertThat(rows.getLast().role()).isEqualTo(EvidenceRole.WAREHOUSE_RECEIPT);
        recorder.verify(10L, sources);
        verify(repository, times(8)).append(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"duplicate","missing-grn","missing-claim","simulation","unknown-claim","wrong-order"})
    void rejectCorruptReplay(String defect) {
        switch (defect) {
            case "duplicate" -> rows.add(rows.getFirst());
            case "missing-grn" -> rows.remove(3);
            case "missing-claim" -> rows.remove(2);
            case "simulation" -> when(sources.simulated()).thenReturn(true);
            case "unknown-claim" -> when(sources.containsClaim(3)).thenReturn(false);
            case "wrong-order" -> when(sources.order()).thenReturn(11L);
        }
        assertThatThrownBy(() -> recorder.verify(10L, sources)).isInstanceOf(IllegalStateException.class);
        verify(repository, times(8)).append(any());
    }
}
