package com.resolveai.incident.repository;

import com.resolveai.incident.entity.BusinessCase;
import com.resolveai.incident.entity.BusinessCaseStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface BusinessCaseRepository extends Repository<BusinessCase, Long> {
    Optional<BusinessCase> findById(Long id);

    Optional<BusinessCase> findByCaseNumber(String caseNumber);

    boolean existsByCaseNumber(String caseNumber);

    List<BusinessCase> findByStatusOrderByCreatedAtDescBusinessCaseIdDesc(BusinessCaseStatus status, Pageable page);

    <S extends BusinessCase> S save(S businessCase);
}
