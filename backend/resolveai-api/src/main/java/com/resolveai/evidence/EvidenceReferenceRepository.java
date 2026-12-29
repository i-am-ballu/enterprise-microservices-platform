package com.resolveai.evidence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
@Transactional(readOnly = true)
class EvidenceReferenceRepository {
    private final EntityManager em;

    EvidenceReferenceRepository(EntityManager em) {
        this.em = em;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Long append(EvidenceReference reference) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Evidence requires a writable transaction");
        }
        if (reference == null || reference.id() != null) {
            throw new IllegalArgumentException("Only fresh evidence can be appended");
        }
        em.persist(reference);
        em.flush();
        return reference.id();
    }

    Optional<EvidenceReference> findById(Long id) {
        return Optional.ofNullable(em.find(EvidenceReference.class, EvidenceReference.positive(id)));
    }

    List<EvidenceReference> findByIncidentId(Long incident, int page, int size) {
        return results(query(incident, "", page, size));
    }

    List<EvidenceReference> findBySource(EvidenceSourceType type, String sourceId, Long incident, int page, int size) {
        if (type == null) {
            throw new IllegalArgumentException("Source type required");
        }
        String canonical = EvidenceReference.canonical(sourceId);
        return results(query(incident, " and e.sourceType = :type and e.sourceRecordId = :source", page, size)
                .setParameter("type", type).setParameter("source", canonical));
    }

    List<EvidenceReference> findByIncidentIdObservedThrough(Long incident, LocalDateTime cutoff, int page, int size) {
        if (cutoff == null || cutoff.getYear() < 1000 || cutoff.getYear() > 9999
                || cutoff.getNano() % 1_000_000 != 0) {
            throw new IllegalArgumentException("UTC DATETIME(3) cutoff required");
        }
        return results(query(incident, " and e.observedAt <= :cutoff", page, size).setParameter("cutoff", cutoff));
    }

    private TypedQuery<EvidenceReference> query(Long incident, String filter, int page, int size) {
        long id = EvidenceReference.positive(incident);
        if (page < 0 || size < 1 || size > 100 || (long) page * size + size > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid evidence page");
        }
        return em.createQuery("select e from EvidenceReference e where e.incidentId = :incident"
                        + filter + " order by e.observedAt, e.id", EvidenceReference.class)
                .setParameter("incident", id).setFirstResult(page * size).setMaxResults(size);
    }

    private List<EvidenceReference> results(TypedQuery<EvidenceReference> query) {
        return List.copyOf(query.getResultList());
    }
}
