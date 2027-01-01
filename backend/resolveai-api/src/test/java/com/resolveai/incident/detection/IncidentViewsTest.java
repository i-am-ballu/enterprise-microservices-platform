package com.resolveai.incident.detection;

import com.resolveai.impact.ImpactAssessment;
import com.resolveai.investigation.Investigation;
import com.resolveai.impact.BusinessImpactAnalysis;
import com.resolveai.procurement.assessment.ImpactSources;
import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static com.resolveai.investigation.Investigation.*;
import static org.assertj.core.api.Assertions.assertThat;

class IncidentViewsTest {
    @Test
    void investigationExcludesCrossOrderReferencesAndPreservesPrecision() {
        var finding = new Finding(Kind.MANUAL_REVIEW_REQUIRED, "COMPETING_DEMAND", "Demand needs review.",
                Optional.of(new Quantity(new BigDecimal("999999999999999.0001"), "EA")),
                List.of(new Reference(Source.PO_LINE, 5), new Reference(Source.PRODUCTION_REQUIREMENT, 13)),
                List.of("ALLOCATION_UNVERIFIED"));
        var view = IncidentViews.investigation(new Investigation(1,2,3,5,7,false, Instant.EPOCH,
                ImpactAssessment.Status.REVIEW_REQUIRED,List.of(finding)));
        assertThat(view.operationalStatus()).isEqualTo("REVIEW_REQUIRED");
        assertThat(view.findings().getFirst().references()).containsExactly(new IncidentViews.Reference("PO_LINE", "5"));
        assertThat(view.findings().getFirst().value()).isEqualTo("999999999999999.0001");
    }

    private IncidentViews.Discrepancy render(List<ImpactSources.Issue> issues) {
        var claim = new Statement(9, 1, null, new BigDecimal("1000"), null);
        var line = new Line(3, 6, "EA", claim.quantity(), Optional.of(new BigDecimal("700.0001")),
                List.of(8L), new History(List.of(claim), List.of(), Optional.of(claim)),
                new History(List.of(), List.of(), Optional.empty()));
        var snapshot = new Snapshot(1, true, Reliability.DETERMINATE, List.of(), List.of(), List.of(line));
        var detected = DeliveryDiscrepancyEvaluator.evaluate(snapshot, 3L, Instant.EPOCH).lines().getFirst();
        var facts = new ImpactSources(1, 3, 6, "EA", true, Instant.EPOCH, List.of(), List.of(), List.of(),
                Optional.empty(), issues);
        var impact = new BusinessImpactAnalysis().evaluate(7, 2, List.of(4L), line, snapshot.reliability(),
                List.of(), List.of(), facts, detected.outstanding(), true);
        return IncidentViews.discrepancy(new IncidentImpactService.Position(impact, detected));
    }

    @Test
    void usesExactDetectorResult() {
        var dto = render(List.of());
        assertThat(dto.claimMinusReceived()).isEqualTo("299.9999");
        assertThat(dto.comparison()).isEqualTo("CLAIM_EXCEEDS_RECEIPT");
        assertThat(dto.findings()).containsExactly("PARTIAL_DELIVERY");
    }

    @Test
    void futureReceiptCannotBeReconstructedFromDerivedFields() {
        var dto = render(List.of(ImpactSources.Issue.FUTURE_RECEIPT));
        assertThat(dto.received()).isNull();
        assertThat(dto.excess()).isNull();
        assertThat(dto.outstanding()).isNull();
        assertThat(dto.claimMinusReceived()).isNull();
        assertThat(dto.position()).isEqualTo("UNDETERMINED");
        assertThat(dto.findings()).isEmpty();
    }

    @Test
    void futureClaimDoesNotSuppressValidReceipt() {
        var dto = render(List.of(ImpactSources.Issue.FUTURE_CLAIM));
        assertThat(dto.received()).isEqualTo("700.0001");
        assertThat(dto.claimed()).isNull();
        assertThat(dto.comparison()).isNull();
        assertThat(dto.commitmentTiming()).isNull();
        assertThat(dto.claimMinusReceived()).isNull();
        assertThat(dto.partialDelivery()).isFalse();
    }
}
