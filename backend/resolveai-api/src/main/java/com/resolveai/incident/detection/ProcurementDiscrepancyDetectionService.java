package com.resolveai.incident.detection;

import com.resolveai.procurement.assessment.ProcurementDiscrepancySource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.temporal.ChronoUnit;

@Service
class ProcurementDiscrepancyDetectionService {
    private final ProcurementDiscrepancySource source;
    private final Clock clock;

    @Autowired
    ProcurementDiscrepancyDetectionService(ProcurementDiscrepancySource source) {
        this(source, Clock.systemUTC());
    }

    ProcurementDiscrepancyDetectionService(ProcurementDiscrepancySource source, Clock clock) {
        this.source = source;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ProcurementDiscrepancyAssessment detect(long orderId, Long lineId) {
        if (orderId <= 0 || (lineId != null && lineId <= 0)) {
            throw new IllegalArgumentException("Positive order and line IDs required");
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Missing detection transaction");
        }
        var snapshot = source.read(orderId);
        if (snapshot.orderId() != orderId) throw new IllegalStateException("Unexpected order");
        return DeliveryDiscrepancyEvaluator.evaluate(snapshot, lineId, clock.instant().truncatedTo(ChronoUnit.MILLIS));
    }
}
