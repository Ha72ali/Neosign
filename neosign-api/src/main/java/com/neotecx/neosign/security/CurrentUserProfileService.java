package com.neotecx.neosign.security;

import com.neotecx.neosign.platform.PlatformAuthorizationService;
import com.neotecx.neosign.security.dto.CurrentUserResponse;
import com.neotecx.neosign.user.User;
import com.neotecx.neosign.user.UserRepository;
import com.neotecx.neosign.user.UserStatus;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CurrentUserProfileService {

    private final CurrentUserService currentUserService;
    private final UserRepository userRepository;
    private final PlatformAuthorizationService platformAuthorizationService;

    public CurrentUserProfileService(
            CurrentUserService currentUserService,
            UserRepository userRepository,
            PlatformAuthorizationService platformAuthorizationService) {

        this.currentUserService = currentUserService;
        this.userRepository = userRepository;
        this.platformAuthorizationService = platformAuthorizationService;
    }

    @Transactional(readOnly = true)
    public CurrentUserResponse getCurrentUser() {

        Long userId = currentUserService.requireCurrentUserId();

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Authentication required"
                ));

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authentication required"
            );
        }

        boolean platformAdmin =
                platformAuthorizationService.isPlatformAdmin();

        return new CurrentUserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                platformAdmin
        );
    }
}
