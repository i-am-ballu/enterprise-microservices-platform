package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.ProductionRequirement;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ProductionRequirementRepository extends Repository<ProductionRequirement, Long> {
    Optional<ProductionRequirement> findById(Long id);

    @Query("""
            select e from ProductionRequirement e where e.purchaseOrderLine.poLineId = ?1 and e.simulated = ?2
            order by e.requiredBy, e.productionRequirementId
            """)
    List<ProductionRequirement> findByOrderLineAndContext(Long poLineId, boolean simulated);

    @Query("""
            select r from ProductionRequirement r where r.purchaseOrderLine.poLineId = ?1
              and r.simulated = ?2 and r.requiredBy <= ?3
            order by r.requiredBy, r.productionRequirementId
            """)
    List<ProductionRequirement> findDueBy(Long poLineId, boolean simulated, LocalDateTime deadlineUtc);

    @Query("""
            select e from ProductionRequirement e where e.purchaseOrderLine.poLineId = ?1 and e.sourceReference = ?2
            order by e.requiredBy, e.productionRequirementId
            """)
    List<ProductionRequirement> findByOrderLineAndSourceReference(Long poLineId, String sourceReference);

    <S extends ProductionRequirement> S save(S evidence);
}
