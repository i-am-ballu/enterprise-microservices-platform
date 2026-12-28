package com.resolveai.incident.repository;

import com.resolveai.incident.entity.DeliveryIncident;
import com.resolveai.incident.entity.DeliveryIncidentStatus;
import com.resolveai.incident.entity.DeliveryIncidentType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface DeliveryIncidentRepository extends Repository<DeliveryIncident, Long> {
    Optional<DeliveryIncident> findById(Long id);

    @Query("""
            select i from DeliveryIncident i where i.businessCase.businessCaseId = ?1
            order by i.detectedAt, i.deliveryIncidentId
            """)
    List<DeliveryIncident> findByBusinessCaseId(Long caseId);

    @Query("""
            select i from DeliveryIncident i where i.purchaseOrderId = ?1
            order by i.detectedAt, i.deliveryIncidentId
            """)
    List<DeliveryIncident> findByPurchaseOrderId(Long orderId);

    @Query("""
            select i from DeliveryIncident i where i.purchaseOrderId = ?1 and i.poLineId = ?2
            order by i.detectedAt, i.deliveryIncidentId
            """)
    List<DeliveryIncident> findByOrderLineScope(Long orderId, Long lineId);

    // A null line is an exact PO-wide scope. Never choose a canonical incident here.
    @Query("""
            select i from DeliveryIncident i
            where i.purchaseOrderId = ?1 and (i.poLineId = ?2 or (i.poLineId is null and ?2 is null))
              and i.incidentType = ?3 and i.status = com.resolveai.incident.entity.DeliveryIncidentStatus.OPEN
            order by i.detectedAt, i.deliveryIncidentId
            """)
    List<DeliveryIncident> findOpenCandidates(Long orderId, Long lineId, DeliveryIncidentType type);

    @Query("""
            select i from DeliveryIncident i where i.status = ?1
            order by i.detectedAt desc, i.deliveryIncidentId desc
            """)
    List<DeliveryIncident> findByStatus(DeliveryIncidentStatus status, Pageable page);

    <S extends DeliveryIncident> S save(S incident);
}
