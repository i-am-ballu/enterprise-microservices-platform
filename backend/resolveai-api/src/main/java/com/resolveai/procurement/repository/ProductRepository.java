package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.Product;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface ProductRepository extends Repository<Product, Long> {

    Optional<Product> findById(Long productId);

    Optional<Product> findByProductCode(String productCode);

    Optional<Product> findByProductCodeAndActiveTrue(String productCode);

    boolean existsByProductCode(String productCode);

    <S extends Product> S save(S product);
}
