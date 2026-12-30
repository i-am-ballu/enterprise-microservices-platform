package com.resolveai.procurement.review;

import com.resolveai.audit.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
class WarehouseReviewRecordingService implements WarehouseReviewRecorder {
    private final WarehouseReviewAuthorization authorization;
    private final WarehouseReviewLocks locks;
    private final WarehouseReceiptReviewRepository reviews;
    private final AuditRecorder audit;

    WarehouseReviewRecordingService(WarehouseReviewAuthorization authorization, WarehouseReviewLocks locks,
                                    WarehouseReceiptReviewRepository reviews, AuditRecorder audit) {
        this.authorization = authorization;
        this.locks = locks;
        this.reviews = reviews;
        this.audit = audit;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long recordMandatory(WarehouseReviewCommand command) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Writable owner transaction required");
        }
        long actor = authorization.authenticatedReviewer();
        if (command == null || command.evidenceReferenceId() != null) {
            throw new IllegalArgumentException("Supply a decision without an evidence association");
        }

        Long other = command.relatedGrnId();
        GoodsReceiptNoteView related = other != null && other < command.grnId() ? locks.lock(other) : null;
        var receipt = locks.lock(command.grnId());
        if (other != null && related == null) {
            related = locks.lock(other);
        }
        locks.verifySimulation(receipt);
        authorization.verify(actor, receipt);
        if (related != null) {
            authorization.verify(actor, related);
        }
        var replay = reviews.findByRequestIdForUpdate(command.requestId());
        if (replay.isPresent()) {
            if (!replay.get().matches(command, actor, receipt.simulated())) {
                throw new WarehouseReviewConflictException("Request already used");
            }
            return replay.get().id();
        }

        locks.verifyRevision(receipt.id(), command.expectedRevision());
        receipt.validate(command.outcome(), related);
        locks.verifyScope(command);
        long id = reviews.append(new WarehouseReceiptReview(command, actor, receipt.simulated()));
        Long event = audit.recordMandatory(new AuditEventCommand(null, AuditActorType.USER, actor,
                AuditAction.RECEIPT_CONFLICT_REVIEWED, receipt.id(), AuditEventCommand.newCorrelationId(),
                new AuditEventCommand.Source(AuditEntityType.WAREHOUSE_RECEIPT_REVIEW, id), null));
        if (event == null || event <= 0) {
            throw new IllegalStateException("Missing mandatory review audit");
        }
        return id;
    }
}
