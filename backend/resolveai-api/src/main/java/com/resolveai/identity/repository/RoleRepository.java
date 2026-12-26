package com.resolveai.identity.repository;

import com.resolveai.identity.entity.Role;
import com.resolveai.identity.entity.RoleCode;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface RoleRepository extends Repository<Role, Long> {

    Optional<Role> findById(Long roleId);

    Optional<Role> findByRoleCode(RoleCode roleCode);

    /** V1 constrains the role catalog to approved human role codes. */
    List<Role> findAll();

    boolean existsByRoleCode(RoleCode roleCode);
}
