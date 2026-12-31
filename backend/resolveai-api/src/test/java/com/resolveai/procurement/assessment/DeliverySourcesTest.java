package com.resolveai.procurement.assessment;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

class DeliverySourcesTest {
    @ParameterizedTest
    @CsvSource({"0,1,2,3,4", "1,-1,2,3,4", "1,2,7,3,4", "1,2,2,0,4", "1,2,2,3,0"})
    void invalidScopeOrSource(long order, long line, long claim, long receipt, long grn) {
        assertThatThrownBy(() -> new DeliverySources(order, line, claim, true, Map.of(receipt, grn),
                Set.of(receipt), Set.of(2L))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void missingContributorCannotBeInvented() {
        assertThatThrownBy(() -> new DeliverySources(1, 2, 3, true, Map.of(4L, 5L),
                Set.of(4L, 6L), Set.of(3L))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void replayCanCheckEarlierScopedContributorsWithoutChangingCurrentSet() {
        var map = new HashMap<>(Map.of(4L, 5L, 6L, 7L));
        var sources = new DeliverySources(1, 2, 3, false, map, Set.of(6L), Set.of(3L, 8L));
        map.clear();
        assertThat(sources.receipts(Set.of(4L))).containsExactly(entry(4L, 5L));
        assertThat(sources.contributors()).containsExactly(6L);
        assertThat(sources.containsClaim(8)).isTrue();
        assertThatThrownBy(() -> sources.receipts(Set.of(9L))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> sources.contributors().clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}
