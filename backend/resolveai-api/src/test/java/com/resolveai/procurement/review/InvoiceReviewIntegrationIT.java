package com.resolveai.procurement.review;

import com.resolveai.approval.InvoiceReviews;
import com.resolveai.approval.ReviewPolicy;
import com.resolveai.identity.service.UserInfo;
import com.resolveai.procurement.assessment.InvoiceReconciliation;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Set;

import static com.resolveai.identity.entity.RoleCode.AUTHORIZED_FINANCE_USER;
import static org.assertj.core.api.Assertions.*;

/** Explicit opt-in after V15 authorization. Inherits TestDatabaseGuard, rollback and fixture cleanup. */
class InvoiceReviewIntegrationIT extends AuditedIncidentFixture {
    @Autowired InvoiceReviews reviews;
    long reviewer, review, invoice;

    @BeforeEach void assign() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE version='15' AND success=1",
                Integer.class)).isOne();
        reviewer = finance();
        jdbc.update("""
                INSERT INTO procurement_invoice(supplier_invoice_number,supplier_id,purchase_order_id,invoice_date,
                    source_reference,is_simulated) VALUES (?,?,?,UTC_DATE(),'Fixture',1)
                """,f.code,f.supplier,f.order);
        invoice = f.last();
        jdbc.update("""
                INSERT INTO procurement_invoice_line(procurement_invoice_id,purchase_order_id,po_line_id,invoiced_quantity)
                VALUES (?,?,?,1000)
                """,invoice,f.order,f.line);
        jdbc.update("""
                INSERT INTO invoice_review(business_case_id,delivery_incident_id,procurement_invoice_id,purchase_order_id,
                    po_line_id,requested_by_user_id,requested_action,review_status,request_evidence)
                VALUES (?,?,?,?,?,?,'REQUEST_FINANCE_REVIEW','PENDING_REVIEW',JSON_OBJECT('fixture',true))
                """,parent,incident,invoice,f.order,f.line,f.actor);
        review=f.last();
        jdbc.update("""
                INSERT INTO approval_assignment(invoice_review_id,user_id,assigned_by_user_id,permission_code,active)
                VALUES (?,?,?,'REVIEW_INVOICE',1)
                """,review,reviewer,f.actor);
        login(reviewer);
    }

    private long finance() {
        long id=f.user();
        jdbc.update("INSERT INTO user_role(user_id,role_id) SELECT ?,role_id FROM `role` WHERE role_code='AUTHORIZED_FINANCE_USER'",id);
        return id;
    }

    private void login(long id) {
        var user=new UserInfo(id,"fixture","Finance",true,Set.of(AUTHORIZED_FINANCE_USER));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user,null,List.of(new SimpleGrantedAuthority("ROLE_AUTHORIZED_FINANCE_USER"))));
    }

    @Test void sameRoleDoesNotConferAssignment() {
        login(finance());
        assertThat(reviews.list(0).items()).isEmpty();
        assertThatThrownBy(() -> reviews.detail(review)).isInstanceOf(ReviewPolicy.Hidden.class);
    }

    @Test void refreshedReceiptsChangeEvidenceButNeverApprove() {
        var before=reviews.detail(review);
        assertThat(before.evidence().received()).isEqualTo("700.0000");
        assertThat(before.evidence().match()).isEqualTo(InvoiceReconciliation.Match.MISMATCH);
        f.receipt(f.line,300);
        var after=reviews.detail(review);
        assertThat(after.evidenceVersion()).isNotEqualTo(before.evidenceVersion());
        assertThat(after.evidence().match()).isEqualTo(InvoiceReconciliation.Match.MATCHED);
        assertThat(after.review().status()).isEqualTo(ReviewPolicy.State.PENDING_REVIEW);
        assertThat(after.history()).isEmpty();
    }

    @Test void ambiguousInvoiceCannotBeApprovedByLine() {
        jdbc.update("""
                INSERT INTO procurement_invoice_line(procurement_invoice_id,purchase_order_id,po_line_id,invoiced_quantity)
                VALUES (?,?,?,1)
                """,invoice,f.order,f.line);
        assertThatThrownBy(() -> reviews.detail(review)).isInstanceOf(InvoiceReconciliation.UnsupportedInvoice.class);
    }

    @Test void callerCannotCommitInsideFixtureTransaction() {
        assertThatThrownBy(() -> reviews.decide(review,new ReviewPolicy.Command(ReviewPolicy.Decision.START,
                "Checking",reviews.detail(review).evidenceVersion()))).isInstanceOf(ReviewPolicy.Conflict.class);
    }
}
