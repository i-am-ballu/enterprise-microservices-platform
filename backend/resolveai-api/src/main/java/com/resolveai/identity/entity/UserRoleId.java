package com.resolveai.identity.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

/**
 * Identity IDs use the intersection of BIGINT UNSIGNED and Java Long
 * (0 through 9,223,372,036,854,775,807). Generated IDs start at 1.
 */
@Embeddable
public class UserRoleId implements Serializable {

    @Column(name = "user_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long userId;

    @Column(name = "role_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long roleId;

    protected UserRoleId() {
    }

    public UserRoleId(Long userId, Long roleId) {
        this.userId = Objects.requireNonNull(userId);
        this.roleId = Objects.requireNonNull(roleId);
    }

    public Long getUserId() {
        return userId;
    }

    public Long getRoleId() {
        return roleId;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof UserRoleId that
                && Objects.equals(userId, that.userId)
                && Objects.equals(roleId, that.roleId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, roleId);
    }
}
