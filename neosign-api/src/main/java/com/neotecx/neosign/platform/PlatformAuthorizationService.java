
package com.neotecx.neosign.platform;

import com.neotecx.neosign.security.CurrentUserService;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PlatformAuthorizationService {

    private static final String PLATFORM_ADMIN = "PLATFORM_ADMIN";

    private final PlatformRoleRepository platformRoleRepository;
    private final CurrentUserService currentUserService;

    public PlatformAuthorizationService(
            PlatformRoleRepository platformRoleRepository,
            CurrentUserService currentUserService) {

        this.platformRoleRepository = platformRoleRepository;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public void requirePlatformAdmin() {

        Long userId = currentUserService.requireCurrentUserId();

        Integer hasRole = platformRoleRepository.hasActivePlatformRole(
                userId,
                PLATFORM_ADMIN
        );

        if (hasRole == null || hasRole != 1) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Platform administrator access required"
            );
        }
    }
}