package com.resolveai.incident.detection;

/** Internal human command. No caller-supplied identity, finding, provenance or case. */
public interface DeliveryIncidentCreator {
    enum Status { CREATED, ALREADY_OPEN, NO_SUPPORTED_DISCREPANCY, REVIEW_REQUIRED, INSUFFICIENT_EVIDENCE }

    record Result(Status status, Long businessCaseId, Long incidentId) {}

    Result create(long order, long line);
}
