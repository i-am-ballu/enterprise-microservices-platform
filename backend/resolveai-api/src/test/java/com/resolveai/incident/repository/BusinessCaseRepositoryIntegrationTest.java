package com.resolveai.incident.repository;

import com.resolveai.incident.entity.BusinessCase;
import com.resolveai.incident.entity.BusinessCaseStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageRequest;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class BusinessCaseRepositoryIntegrationTest extends IncidentTestSupport {
    private static final String INSERT = """
            INSERT INTO business_case (case_number, title, created_by_user_id, status) VALUES (?, ?, ?, ?)
            """;

    @Test
    void persistsNormalizedCase() {
        var saved = cases.save(new BusinessCase(" " + code.toLowerCase(Locale.ROOT), " Case Title ", creatorId));
        reload();
        assertThat(saved.getBusinessCaseId()).isPositive();
        var stored = cases.findById(saved.getBusinessCaseId()).orElseThrow();
        assertThat(stored.getCaseNumber()).isEqualTo(code);
        assertThat(stored.getTitle()).isEqualTo("Case Title");
        assertThat(stored.getStatus()).isEqualTo(BusinessCaseStatus.OPEN);
    }

    @Test
    void findsDatabaseEquivalentNumbers() {
        assertThat(cases.existsByCaseNumber(code)).isFalse();
        var saved = saveCase();
        reload();
        assertThat(cases.existsByCaseNumber(code)).isTrue();
        assertThat(cases.findByCaseNumber(code.toLowerCase(Locale.ROOT)).orElseThrow().getBusinessCaseId())
                .isEqualTo(saved.getBusinessCaseId());
    }

    @Test
    void rejectsCaseAndAccentCollision() {
        saveCase();
        em.flush();
        rejects(1062, "uq_business_case_number", () ->
                jdbc.update(INSERT, "ít" + code.substring(2), "Title", creatorId, "OPEN"));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, Long.MAX_VALUE})
    void rejectsInvalidCreator(long id) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE user_id = ?", Integer.class, id)).isZero();
        rejectsReference(id, "fk_business_case_creator", "chk_business_case_creator_positive",
                () -> jdbc.update(INSERT, code, "Title", id, "OPEN"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"number", "title"})
    void rejectsBlankText(String field) {
        rejects(3819, "chk_business_case_" + field, () -> jdbc.update(INSERT,
                field.equals("number") ? " " : code, field.equals("title") ? " " : "Title", creatorId, "OPEN"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"open", "CLOSED"})
    void rejectsInvalidStatus(String status) {
        rejects(3819, "chk_business_case_status", () -> jdbc.update(INSERT, code, "Title", creatorId, status));
    }

    @Test
    void preservesCreatorAfterDeactivation() {
        var saved = saveCase();
        reload();
        jdbc.update("UPDATE app_user SET active = 0 WHERE user_id = ?", creatorId);
        assertThat(cases.findById(saved.getBusinessCaseId()).orElseThrow().getCreatedByUserId()).isEqualTo(creatorId);
    }

    @Test
    void pagesNewestFirst() {
        var first = saveCase();
        var second = cases.save(new BusinessCase(code + "-B", "Other", creatorId));
        reload();
        assertThat(cases.findByStatusOrderByCreatedAtDescBusinessCaseIdDesc(BusinessCaseStatus.OPEN, PageRequest.of(0, 2)))
                .extracting(BusinessCase::getBusinessCaseId)
                .containsExactly(second.getBusinessCaseId(), first.getBusinessCaseId());
    }

    @Test
    void storesUtcMilliseconds() {
        var saved = saveCase();
        reload();
        var stored = cases.findById(saved.getBusinessCaseId()).orElseThrow();
        verifyTime("SELECT CAST(created_at AS CHAR) FROM business_case WHERE business_case_id = ?",
                saved.getBusinessCaseId(), saved.getCreatedAt(), stored.getCreatedAt());
    }
}
