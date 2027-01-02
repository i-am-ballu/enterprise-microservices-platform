package com.resolveai.procurement.review;

import com.resolveai.incident.entity.BusinessCase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class IncidentApiIntegrationTest extends AuditedIncidentFixture {
    @Autowired MockMvc mvc;

    private ResultActions read(IncidentFixture actor, String suffix) throws Exception {
        actor.login();
        return mvc.perform(get("/api/incidents" + suffix)
                .with(authentication(SecurityContextHolder.getContext().getAuthentication())));
    }

    private ResultActions own(String suffix) throws Exception {
        return read(f, "/" + incident + suffix).andExpect(status().isOk());
    }

    @Test
    void ownerDetailHasValidatedScope() throws Exception {
        own("").andExpect(jsonPath("$.incident.incidentId").value(Long.toString(incident)))
                .andExpect(jsonPath("$.incident.status").value("OPEN"))
                .andExpect(jsonPath("$.context.simulated").value(true))
                .andExpect(jsonPath("$.evidenceCount").value(5))
                .andExpect(jsonPath("$.incident.createdByUserId").doesNotExist());
    }

    @Test
    void foreignAndMissingResourcesAreIndistinguishable() throws Exception {
        var other = new IncidentFixture(jdbc);
        for (String suffix : List.of("", "/audit", "/discrepancy", "/evidence", "/impact", "/investigation")) {
            var foreign = read(other,"/" + incident + suffix).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error").value("INCIDENT_NOT_FOUND")).andReturn().getResponse();
            read(other, "/" + Long.MAX_VALUE + suffix).andExpect(status().isNotFound())
                    .andExpect(content().string(foreign.getContentAsString()));
        }
        read(other, "").andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void creatorFilteringPrecedesPagingWithStableTieBreak() throws Exception {
        var more = new IncidentFixture(jdbc);
        var second = cases.save(new BusinessCase(more.code, "Fixture", f.actor));
        String tied = """
                INSERT INTO delivery_incident(business_case_id,purchase_order_id,po_line_id,incident_type,status,priority,detected_at)
                SELECT ?,?,?,'PARTIAL_DELIVERY','OPEN','UNASSESSED',detected_at
                FROM delivery_incident WHERE delivery_incident_id=?
                """;
        jdbc.update(tied, second.getBusinessCaseId(), more.order, more.line, incident);
        long id = more.last();
        var foreign = new IncidentFixture(jdbc);
        var hidden = cases.save(new BusinessCase(foreign.code, "Fixture", foreign.actor));
        jdbc.update(tied, hidden.getBusinessCaseId(), foreign.order, foreign.line, incident);
        read(f,"?size=1").andExpect(status().isOk()).andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.items[0].incidentId").value(Long.toString(id)));
        read(f,"?page=1&size=1").andExpect(status().isOk()).andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.items[0].incidentId").value(Long.toString(incident)));
    }

    @Test
    void historicalEvidenceIsMinimized() throws Exception {
        own("/evidence").andExpect(jsonPath("$.items.length()").value(5))
                .andExpect(jsonPath("$.items[0].sourceType").value("PURCHASE_ORDER"))
                .andExpect(jsonPath("$.items[0].sourceId").value(Long.toString(f.order)))
                .andExpect(jsonPath("$.items[0].sourceLabel").doesNotExist());
    }

    @Test
    void auditIsOrderedAndRedacted() throws Exception {
        own("/audit").andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].action").value("BUSINESS_CASE_CREATED"))
                .andExpect(jsonPath("$.items[2].action").value("INCIDENT_EVIDENCE_CORRELATED"))
                .andExpect(jsonPath("$.items[0].details").doesNotExist())
                .andExpect(jsonPath("$.items[0].actorUserId").doesNotExist());
    }

    @Test
    void completionDoesNotCloseTheIncident() throws Exception {
        own("/discrepancy").andExpect(jsonPath("$.partialDelivery").value(true))
                .andExpect(jsonPath("$.outstanding").value("300.0000"));
        f.receipt(f.line, 300);
        own("/discrepancy").andExpect(jsonPath("$.partialDelivery").value(false))
                .andExpect(jsonPath("$.outstanding").value("0.0000"));
        own("").andExpect(jsonPath("$.incident.status").value("OPEN"));
    }

    @Test
    void conditionalShortageIsNeverOperational() throws Exception {
        awaitLaterObservation();
        balance(product,700,0,1);
        own("/impact").andExpect(jsonPath("$.operationalStatus").value("UNKNOWN"))
                .andExpect(jsonPath("$.simulation.potentialShortage").value("200.0000"))
                .andExpect(jsonPath("$.simulation.assumptions.length()").value(3))
                .andExpect(jsonPath("$.potentialShortage").doesNotExist());
    }

    @Test
    void investigationRetainsHistoricalContextWithoutWriting() throws Exception {
        own("/investigation").andExpect(jsonPath("$.operationalStatus").value("UNKNOWN"))
                .andExpect(jsonPath("$.findings[0].code").value("INCIDENT_RECORDED"))
                .andExpect(jsonPath("$.findings[?(@.code == 'PARTIAL_DELIVERY')]").isNotEmpty());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE business_case_id=?", Integer.class, parent))
                .isEqualTo(3);
    }

    @Test
    void planTracksCurrentReceiptsWithoutChangingHistory() throws Exception {
        own("/investigation")
                .andExpect(jsonPath("$.recommendations[?(@.action == 'PREPARE_CLARIFICATION')]").isNotEmpty());
        f.receipt(f.line, 300);
        own("/investigation")
                .andExpect(jsonPath("$.recommendations[?(@.action == 'PREPARE_CLARIFICATION')]").isEmpty())
                .andExpect(jsonPath("$.recommendations[?(@.action == 'VERIFY_DELIVERY')]").isNotEmpty());
        own("").andExpect(jsonPath("$.incident.status").value("OPEN"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE business_case_id=?", Integer.class, parent))
                .isEqualTo(3);
    }
}
