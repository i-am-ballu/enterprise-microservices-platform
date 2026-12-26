package com.resolveai.identity.service;

import com.resolveai.identity.entity.RoleCode;

import java.util.Set;

/** Read-only account snapshots. No method verifies credentials or authorizes an action. */
public interface IdentityService {

    UserInfo getUserById(Long userId);

    UserInfo getUserByUsername(String username);

    /** Missing and inactive accounts both raise ActiveUserUnavailableException. */
    UserInfo getActiveUserByUsername(String username);

    /** Returns no effective roles for inactive users. Missing users raise UserNotFoundException. */
    Set<RoleCode> getRoleCodes(Long userId);
}
