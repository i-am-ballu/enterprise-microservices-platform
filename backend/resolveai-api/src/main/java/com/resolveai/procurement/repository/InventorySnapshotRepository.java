package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.InventorySnapshot;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface InventorySnapshotRepository extends Repository<InventorySnapshot, Long> {
    Optional<InventorySnapshot> findById(Long id);

    @Query("""
            select e from InventorySnapshot e where e.product.productId = ?1 and e.simulated = ?2
            order by e.snapshotAt, e.inventorySnapshotId
            """)
    List<InventorySnapshot> findHistoryByProductAndContext(Long productId, boolean simulated);

    // Both filters apply inside the maximum and to the returned ties, including late arrivals.
    @Query("""
            select s from InventorySnapshot s
            where s.product.productId = ?1 and s.simulated = ?2 and s.recordedAt <= ?4
              and s.snapshotAt = (
                select max(c.snapshotAt) from InventorySnapshot c
                where c.product.productId = ?1 and c.simulated = ?2
                  and c.snapshotAt <= ?3 and c.recordedAt <= ?4
              )
            order by s.inventorySnapshotId
            """)
    List<InventorySnapshot> findCandidatesAtOrBefore(Long productId, boolean simulated,
                                                      LocalDateTime effectiveUtc, LocalDateTime knownUtc);

    @Query("""
            select e from InventorySnapshot e where e.product.productId = ?1 and e.sourceReference = ?2
            order by e.snapshotAt, e.inventorySnapshotId
            """)
    List<InventorySnapshot> findByProductAndSourceReference(Long productId, String sourceReference);

    <S extends InventorySnapshot> S save(S evidence);
}
