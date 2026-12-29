package com.resolveai.audit;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Internal persistence boundary. No merge, detached entity input or caller-defined ordering. */
@Repository
class AuditEventRepository {
    @PersistenceContext
    private EntityManager em;

    Long append(AuditEvent event) {
        if (event.getAuditEventId() != null) {
            throw new IllegalArgumentException("Only new audit events can be appended");
        }
        em.persist(event);
        em.flush();
        return event.getAuditEventId();
    }

    Optional<AuditEvent> findById(long id) {
        return Optional.ofNullable(em.find(AuditEvent.class, id));
    }

    List<AuditEvent> byCase(long id, int page, int size) {
        return page(query("a.businessCaseId = :id").setParameter("id", id), page, size);
    }

    List<AuditEvent> byActor(long id, int page, int size) {
        return page(query("a.actorUserId = :id").setParameter("id", id), page, size);
    }

    List<AuditEvent> byEntity(AuditEntityType type, long id, int page, int size) {
        return page(query("a.entityType = :type and a.entityId = :id")
                .setParameter("type", type).setParameter("id", id), page, size);
    }

    List<AuditEvent> byCorrelation(UUID correlation, int page, int size) {
        return page(query("a.correlationId = :id").setParameter("id", correlation.toString()), page, size);
    }

    private TypedQuery<AuditEvent> query(String predicate) {
        return em.createQuery("select a from AuditEvent a where " + predicate
                + " order by a.occurredAt, a.auditEventId", AuditEvent.class);
    }

    private List<AuditEvent> page(TypedQuery<AuditEvent> query, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || page > (Integer.MAX_VALUE - size) / size) {
            throw new IllegalArgumentException("Invalid audit page");
        }
        return query.setFirstResult(page * size).setMaxResults(size).getResultList();
    }
}
