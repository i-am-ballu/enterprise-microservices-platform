package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.GoodsReceiptDocumentStatus;
import com.resolveai.procurement.entity.GoodsReceiptNote;
import com.resolveai.procurement.entity.PurchaseOrder;
import com.resolveai.procurement.entity.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoodsReceiptNoteRepositoryIntegrationTest extends GoodsReceiptTestSupport {

    @Test
    void reloadsSourceAndExactDatabaseGeneratedUtcTimestamp() {
        var saved = saveNote(" Grn 01 ", 1, null, null);
        Long id = saved.getGrnId();
        assertThat(id).isPositive();
        assertThat(ZoneOffset.of(jdbc.queryForObject("SELECT @@session.time_zone", String.class)))
                .isEqualTo(ZoneOffset.UTC);
        String raw = jdbc.queryForObject("SELECT CAST(recorded_at AS CHAR) FROM goods_receipt_note WHERE grn_id = ?",
                String.class, id);
        assertThat(raw).matches(".*[.][0-9]{3}");
        var stored = LocalDateTime.parse(raw.replace(' ', 'T'));
        assertThat(saved.getRecordedAt()).isEqualTo(stored);
        reload();

        Long supplierId = supplier.getSupplierId();
        assertThat(notes.existsBySupplier_SupplierIdAndSourceGrnNumberAndDocumentRevision(supplierId, "Grn 01", 1))
                .isTrue();
        var receipt = notes.findByDocumentIdentity(supplierId, "Grn 01", 1).orElseThrow();
        assertThat(receipt.getGrnId()).isEqualTo(id);
        assertThat(receipt.getRecordedAt()).isEqualTo(stored);
        assertThat(receipt.getSupersedes()).isNull();
        assertThat(receipt.getDuplicateOf()).isNull();
        assertThat(receipt.getRecordedByUserId()).isEqualTo(creatorId);
        assertThat(receipt.getReceiptDate()).isEqualTo(date);
        assertThat(receipt.getDocumentStatus()).isEqualTo(GoodsReceiptDocumentStatus.POSTED);
        assertThat(receipt.getSourceGrnNumber()).isEqualTo("Grn 01");
        assertThat(receipt.isSimulated()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Archive/A", "Conflicting payload"})
    void rejectsRepeatedIdentityAtStorageBoundary(String source) {
        saveNote("A", 1, null, null);
        assertThatThrownBy(() -> notes.save(new GoodsReceiptNote(order, "A", 1, date,
                GoodsReceiptDocumentStatus.POSTED, true, source, creatorId, null, null)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_grn_document_identity");
    }

    @Test
    void keepsOriginalAndReplacementLinesAndMultipleDuplicates() {
        var original = saveNote("A", 1, null, null);
        var first = saveLine(original, "700");
        var replacement = saveNote("A", 2, original, null);
        var revised = saveLine(replacement, "650");
        var duplicate = saveNote("B", 1, null, replacement);
        saveLine(duplicate, "650");
        var another = saveNote("C", 1, null, replacement);
        saveLine(another, "650");
        reload();

        assertThat(notes.existsBySupersedes_GrnId(original.getGrnId())).isTrue();
        var loaded = notes.findBySupersedes_GrnId(original.getGrnId()).orElseThrow();
        assertThat(loaded.getGrnId()).isPositive().isEqualTo(replacement.getGrnId());
        assertThat(original.getGrnId()).isPositive();
        assertThat(notes.findById(duplicate.getGrnId()).orElseThrow().getDuplicateOf().getGrnId())
                .isEqualTo(loaded.getGrnId());
        assertThat(loaded.getSupersedes().getGrnId()).isEqualTo(original.getGrnId());
        assertThat(notes.findById(original.getGrnId()).orElseThrow().getDocumentStatus())
                .isEqualTo(GoodsReceiptDocumentStatus.POSTED);
        assertThat(lines.findById(first.getGrnLineId()).orElseThrow().getReceivedQuantity()).isEqualByComparingTo("700");
        assertThat(lines.findById(revised.getGrnLineId()).orElseThrow().getReceivedQuantity()).isEqualByComparingTo("650");
        assertThat(notes.findByDuplicateOf_GrnIdOrderByGrnIdAsc(replacement.getGrnId()))
                .extracting(GoodsReceiptNote::getGrnId).containsExactly(duplicate.getGrnId(), another.getGrnId());
    }

    @Test
    void rejectsBranchingReplacements() {
        var first = saveNote("A", 1, null, null);
        saveNote("A", 2, first, null);
        assertThatThrownBy(() -> saveNote("A", 3, first, null))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_grn_supersedes");
    }

    @ParameterizedTest
    @ValueSource(strings = {"order_supplier", "recorded_by", "supersedes", "duplicate",
            "missing_prior", "missing_canonical", "supplier_correction", "supplier_duplicate"})
    void rejectsInconsistentReferences(String scenario) {
        var target = saveNote("A", 1, null, null);
        var otherSupplier = new Supplier(code + "-B", "Other", true, true);
        em.persist(otherSupplier);
        var otherOrder = orders.save(new PurchaseOrder(code + "-B", otherSupplier, creatorId, date, true));
        var sameSupplierOrder = saveOrder(code + "-C");
        Long id = target.getGrnId();
        switch (scenario) {
            case "order_supplier" -> rejectLink(order, otherSupplier, creatorId, null, null, "order_supplier");
            case "recorded_by" -> rejectLink(order, supplier, 0L, null, null, "recorded_by");
            case "supersedes" -> rejectLink(sameSupplierOrder, supplier, creatorId, id, null, "supersedes");
            case "duplicate" -> rejectLink(sameSupplierOrder, supplier, creatorId, null, id, "duplicate");
            case "missing_prior" -> rejectLink(order, supplier, creatorId, missingGrnId(), null, "supersedes");
            case "missing_canonical" -> rejectLink(order, supplier, creatorId, null, missingGrnId(), "duplicate");
            case "supplier_correction" -> rejectLink(otherOrder, otherSupplier, creatorId, id, null, "supersedes");
            case "supplier_duplicate" -> rejectLink(otherOrder, otherSupplier, creatorId, null, id, "duplicate");
            default -> throw new AssertionError(scenario);
        }
    }

    @Test
    void requiresBothPositiveReferenceChecksToBeEnforced() {
        assertThat(jdbc.queryForList("""
                SELECT constraint_name FROM information_schema.table_constraints
                WHERE table_schema = DATABASE() AND table_name = 'goods_receipt_note'
                  AND constraint_type = 'CHECK' AND enforced = 'YES'
                  AND constraint_name IN ('chk_grn_supersedes_positive', 'chk_grn_duplicate_positive')
                """, String.class)).containsExactlyInAnyOrder("chk_grn_supersedes_positive", "chk_grn_duplicate_positive");
    }

    @ParameterizedTest
    @ValueSource(strings = {"supersedes", "duplicate"})
    void rejectsZeroLinksOnGeneratedIdInserts(String relationship) {
        saveNote("A", 1, null, null);
        Long prior = relationship.equals("supersedes") ? 0L : null;
        Long canonical = relationship.equals("duplicate") ? 0L : null;
        assertThatThrownBy(() -> insert(order, supplier, creatorId, prior, canonical, "POSTED", 1))
                .isInstanceOfSatisfying(DataAccessException.class, ex -> assertZeroLinkRejected(ex, relationship));
    }

    private long missingGrnId() {
        // Avoid zero during a self-referencing INSERT with a generated primary key.
        long id = Long.MAX_VALUE;
        assertThat(notes.findById(id)).as("missing GRN fixture").isEmpty();
        return id;
    }

    private void rejectLink(PurchaseOrder po, Supplier source, Long actor, Long prior, Long canonical, String fk) {
        assertThatThrownBy(() -> insert(po, source, actor, prior, canonical, "POSTED", 1))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("fk_grn_" + fk);
    }

    private void insert(PurchaseOrder po, Supplier source, Long actor, Long prior, Long canonical,
                        String status, int revision) {
        jdbc.update("""
                INSERT INTO goods_receipt_note (supplier_id, purchase_order_id, source_grn_number,
                    document_revision, receipt_date, document_status, supersedes_grn_id, duplicate_of_grn_id,
                    is_simulated, source_reference, recorded_by_user_id)
                VALUES (?, ?, 'B', ?, ?, ?, ?, ?, 1, 'Archive/B', ?)
                """, source.getSupplierId(), po.getPurchaseOrderId(), revision, date, status, prior, canonical, actor);
    }

    @ParameterizedTest
    @ValueSource(strings = {"status", "revision", "relationship"})
    void enforcesSourceChecks(String check) {
        Long link = check.equals("relationship") ? saveNote("A", 1, null, null).getGrnId() : null;
        assertThatThrownBy(() -> insert(order, supplier, creatorId, link, link,
                check.equals("status") ? "posted" : "POSTED", check.equals("revision") ? 0 : 1))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("chk_grn_" + check);
    }

    @Test
    void databaseRejectsRejectedAttemptAsSuccessor() {
        var prior = saveNote("A", 1, null, null);
        assertThatThrownBy(() -> insert(order, supplier, creatorId, prior.getGrnId(), null, "REJECTED", 1))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("chk_grn_rejected_attempt");
    }

    @Test
    void foreignKeysRestrictParentChanges() {
        assertThat(jdbc.queryForList("""
                SELECT constraint_name FROM information_schema.referential_constraints
                WHERE constraint_schema = DATABASE() AND table_name IN ('goods_receipt_note','goods_receipt_line')
                  AND delete_rule IN ('RESTRICT','NO ACTION') AND update_rule IN ('RESTRICT','NO ACTION')
                """, String.class)).containsExactlyInAnyOrder("fk_grn_order_supplier", "fk_grn_recorded_by",
                "fk_grn_supersedes", "fk_grn_duplicate", "fk_grn_line_header", "fk_grn_line_po_line");
    }
}
