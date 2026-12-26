package com.resolveai.identity.repository;

import com.resolveai.identity.entity.AppUser;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface AppUserRepository extends Repository<AppUser, Long> {

    Optional<AppUser> findById(Long userId);

    Optional<AppUser> findByUsername(String username);

    /** Use this lookup for authentication so deactivated accounts are excluded. */
    Optional<AppUser> findByUsernameAndActiveTrue(String username);

    boolean existsByUsername(String username);

    <S extends AppUser> S save(S user);
}
