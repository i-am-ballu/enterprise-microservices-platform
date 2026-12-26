package com.resolveai.identity.service;

import com.resolveai.identity.entity.RoleCode;

import java.util.Set;

public record UserInfo(Long userId, String username, String displayName, boolean active, Set<RoleCode> roles) {
    public UserInfo {
        roles = active ? Set.copyOf(roles) : Set.of();
    }
}
