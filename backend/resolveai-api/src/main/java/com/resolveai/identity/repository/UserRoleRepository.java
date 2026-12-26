package com.resolveai.identity.repository;

import com.resolveai.identity.entity.RoleCode;
import com.resolveai.identity.entity.UserRole;
import com.resolveai.identity.entity.UserRoleId;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface UserRoleRepository extends Repository<UserRole, UserRoleId> {

    @EntityGraph(attributePaths = "role")
    List<UserRole> findAllById_UserId(Long userId);

    boolean existsById(UserRoleId id);

    @Query("select ur.role.roleCode from UserRole ur where ur.id.userId = :userId")
    List<RoleCode> findRoleCodesByUserId(@Param("userId") Long userId);

    <S extends UserRole> S save(S assignment);
}
