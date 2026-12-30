package com.resolveai.procurement.review;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
class WarehouseReceiptReviewRepository {
    @PersistenceContext
    private EntityManager em;

    // Only the recorder appends. A failed flush must escape the owner transaction.
    long append(WarehouseReceiptReview review) {
        if (review.id() != null) {
            throw new IllegalArgumentException("Only new reviews may be appended");
        }
        em.persist(review);
        em.flush();
        return review.id();
    }

    Optional<WarehouseReceiptReview> findByRequestIdForUpdate(String requestId) {
        return Optional.ofNullable((WarehouseReceiptReview) em.createNativeQuery(
                "SELECT * FROM warehouse_receipt_review WHERE request_id=? FOR UPDATE", WarehouseReceiptReview.class)
                .setParameter(1, requestId).getSingleResultOrNull());
    }

    Optional<WarehouseReceiptReview> findById(long id) {
        return Optional.ofNullable(em.find(WarehouseReceiptReview.class, positive(id)));
    }

    Optional<WarehouseReceiptReview> findByGrnIdAndReviewRevision(long id, int revision) {
        return Optional.ofNullable(em.createQuery("""
                select r from WarehouseReceiptReview r where r.grnId=:id and r.revision=:revision
                """, WarehouseReceiptReview.class).setParameter("id", positive(id))
                .setParameter("revision", Math.toIntExact(positive(revision))).getSingleResultOrNull());
    }

    List<WarehouseReceiptReview> findHistoryByGrnId(long id, int page, int size) {
        return page("grnId", id, "revision", page, size);
    }

    List<WarehouseReceiptReview> findByRelatedGrnId(long id, int page, int size) {
        return page("relatedGrnId", id, "reviewedAt, r.id", page, size);
    }

    List<WarehouseReceiptReview> findByEvidenceReferenceId(long id, int page, int size) {
        return page("evidenceReferenceId", id, "reviewedAt, r.id", page, size);
    }

    List<WarehouseReceiptReview> findByReviewerId(long id, int page, int size) {
        return page("reviewer", id, "reviewedAt, r.id", page, size);
    }

    private List<WarehouseReceiptReview> page(String field, long id, String sort, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE - size) {
            throw new IllegalArgumentException("Invalid review page");
        }
        return em.createQuery("select r from WarehouseReceiptReview r where r." + field + "=:id order by r." + sort,
                        WarehouseReceiptReview.class).setParameter("id", positive(id))
                .setFirstResult(page * size).setMaxResults(size).getResultList();
    }

    private long positive(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException("Positive identifier required");
        }
        return id;
    }
}
