package com.resolveai.incident.detection;

import com.resolveai.audit.IncidentTimeline;
import com.resolveai.evidence.IncidentReferences;
import com.resolveai.impact.ImpactAssessment;
import com.resolveai.investigation.Investigation;
import com.resolveai.investigation.ResolutionPlanner;
import com.resolveai.procurement.assessment.ImpactSources.Issue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Wire values use exact decimal and identifier strings for JavaScript consumers. */
public final class IncidentViews {
    private IncidentViews() {}

    public record Summary(String incidentId, String caseId, String orderId, String lineId,
                          String type, String status, String priority, Instant detectedAt, boolean simulated) {}
    public record Page(int page, int size, boolean hasNext, List<Summary> items) {
        public Page { items = List.copyOf(items); }
    }
    public record Context(String incidentId, String orderId, String lineId, String productId,
                          String unit, boolean simulated, Instant evaluatedAt) {}
    public record Detail(Summary incident, Context context, int evidenceCount) {}
    public record Evidence(Context context, List<IncidentReferences.Link> items) {}
    public record Timeline(Context context, List<IncidentTimeline.Event> items) {}
    public record Discrepancy(Context context, String ordered, String claimed, String received,
                              String outstanding, String excess, String position, String comparison,
                              String claimMinusReceived, String commitmentTiming, List<String> findings,
                              boolean partialDelivery, List<String> receiptReasons,
                              List<String> claimIssues) {}
    public record Simulation(String status, String available, String potentialShortage, List<String> assumptions) {}
    public record Observation(String value, String unit, Instant effectiveAt) {}
    public record Requirement(String value, String unit, Instant dueAt) {}
    public record Impact(Context context, String operationalStatus, List<String> reasons,
                         String invoiceQuantity, List<Observation> balances, List<Requirement> requirements,
                         Simulation simulation) {}
    public record Reference(String type, String id) {}
    public record Finding(String kind, String code, String explanation, String value, String unit,
                          List<Reference> references, List<String> reasons) {}
    public record Findings(String incidentId, boolean simulated, Instant evaluatedAt, String operationalStatus,
                           List<Finding> findings, List<ResolutionPlanner.Step> recommendations) {}

    static Context context(ImpactAssessment a) {
        var s = a.sources();
        return new Context(Long.toString(a.incidentId()), Long.toString(s.order()), Long.toString(s.line()),
                Long.toString(s.product()), s.unit(), s.simulated(), s.evaluatedAt());
    }

    private static String decimal(Optional<BigDecimal> quantity) {
        return quantity.map(BigDecimal::toPlainString).orElse(null);
    }

    static Discrepancy discrepancy(IncidentImpactService.Position position) {
        var a = position.impact();
        var result = position.discrepancy();
        // Detection precedes the impact reader's cutoff checks. Never restore fields it withheld.
        boolean receipt = a.position().received().isPresent();
        boolean supplier = !a.sources().issues().contains(Issue.FUTURE_CLAIM);
        var line = a.position();
        return new Discrepancy(context(a), line.ordered().toPlainString(),
                line.claims().effective().map(c -> c.quantity().toPlainString()).orElse(null),
                decimal(line.received()), decimal(a.missing()), receipt ? decimal(result.excess()) : null,
                receipt ? result.position().name() : "UNDETERMINED",
                supplier && receipt ? result.comparison().name() : null,
                supplier && receipt ? decimal(result.claimMinusReceived()) : null,
                supplier ? result.timing().name() : null,
                supplier && receipt ? result.findings().stream().map(Enum::name).toList() : List.of(),
                a.partialDelivery(), a.receiptReasons(),
                line.claims().issues().stream().map(Enum::name).toList());
    }

    static Impact impact(ImpactAssessment a) {
        return new Impact(context(a), a.status().name(), a.reasons().stream().map(Enum::name).toList(),
                decimal(a.invoiceQuantity()),
                a.sources().balances().stream().map(b -> new Observation(b.usable().toPlainString(),
                        b.unit(), b.effective())).toList(),
                a.sources().demands().stream().filter(d -> d.line() == a.sources().line())
                        .map(d -> new Requirement(d.required().toPlainString(), d.unit(), d.due())).toList(),
                a.simulation().map(s -> new Simulation(s.status().name(),
                        s.available().toPlainString(), s.potentialShortage().toPlainString(),
                        s.assumptions().stream().map(Enum::name).toList())).orElse(null));
    }

    static Findings investigation(Investigation result) {
        return new Findings(Long.toString(result.incidentId()), result.simulated(), result.evaluatedAt(),
                result.operationalStatus().name(), result.findings().stream().map(f -> new Finding(
                f.kind().name(), f.code(), f.explanation(), decimal(f.quantity().map(Investigation.Quantity::value)),
                f.quantity().map(Investigation.Quantity::unit).orElse(null),
                f.references().stream().filter(r -> switch (r.type()) {
                    // Order-wide review context and competing production demand may include other lines.
                    case INCIDENT, BUSINESS_CASE, EVIDENCE_REFERENCE, PO_LINE, PRODUCT -> true;
                    default -> false;
                }).map(r -> new Reference(r.type().name(), Long.toString(r.id()))).toList(), f.reasons())).toList(),
                ResolutionPlanner.recommend(result));
    }
}
