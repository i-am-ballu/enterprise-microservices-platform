package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.Supplier;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface SupplierRepository extends Repository<Supplier, Long> {

    Optional<Supplier> findById(Long supplierId);

    Optional<Supplier> findBySupplierCode(String supplierCode);

    Optional<Supplier> findBySupplierCodeAndActiveTrue(String supplierCode);

    boolean existsBySupplierCode(String supplierCode);

    <S extends Supplier> S save(S supplier);
}
