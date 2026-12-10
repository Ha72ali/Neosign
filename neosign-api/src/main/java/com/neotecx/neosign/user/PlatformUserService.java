package com.neotecx.neosign.user;

import com.neotecx.neosign.user.dto.*;
import com.neotecx.neosign.platform.PlatformAuthorizationService;
import com.neotecx.neosign.security.CurrentUserService;

import java.util.Locale;
import java.util.Objects;
import java.nio.charset.StandardCharsets;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@Service
public class PlatformUserService {

    private final UserRepository repository;
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final PlatformAuthorizationService authorization;
    private final CurrentUserService currentUserService;
    private final JdbcTemplate jdbc;
    private final com.neotecx.neosign.membership.TenantAdminGuard tenantAdmins;

    public PlatformUserService(
            UserRepository repository,
            UserService userService,
            PasswordEncoder passwordEncoder,
            PlatformAuthorizationService authorization,
            CurrentUserService currentUserService,
            JdbcTemplate jdbc,
            com.neotecx.neosign.membership.TenantAdminGuard tenantAdmins) {
        this.tenantAdmins = tenantAdmins;

        this.repository = repository;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.authorization = authorization;
        this.currentUserService = currentUserService;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> findAll(
            String search,
            UserStatus status,
            int page,
            int size) {

        authorization.requirePlatformAdmin();

        String query = search == null
            ? ""
            : search.trim().toLowerCase(Locale.ROOT);

        PageRequest pageable = PageRequest.of(
            Math.max(page, 0),
            Math.min(Math.max(size, 1), 100),
            Sort.by(Sort.Direction.DESC, "id")
        );

        return repository.searchUsers(
            query, status, pageable
        ).map(UserResponse::from);
    }

    @Transactional(readOnly = true)
    public UserResponse findById(Long id) {

        authorization.requirePlatformAdmin();

        return UserResponse.from(userService.findById(id));
    }

    @Transactional
    public UserResponse create(CreateUserRequest request) {

        authorization.requirePlatformAdmin();

        if (request.password()
                .getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Password exceeds BCrypt byte limit"
            );
        }

        User user = userService.createPendingUser(
            request.email(),
            request.fullName()
        );

        user.updatePasswordHash(
            passwordEncoder.encode(request.password())
        );

        user.updateStatus(UserStatus.ACTIVE);

        try {
            return UserResponse.from(
                repository.saveAndFlush(user)
            );
        } catch (DataIntegrityViolationException exception) {

            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "User could not be created"
            );
        }
    }

    @Transactional
    public UserResponse update(
            Long id,
            UpdateUserRequest request) {

        authorization.requirePlatformAdmin();

        User user = userService.findById(id);

        protectPlatformAccount(id);

        user.updateFullName(request.fullName().trim());

        return UserResponse.from(
            repository.saveAndFlush(user)
        );
    }

    @Transactional
    public UserResponse updateStatus(
            Long id,
            UserStatus status) {

        authorization.requirePlatformAdmin();

        if (Objects.equals(
                id,
                currentUserService.requireCurrentUserId())) {

            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "You cannot change your own account status"
            );
        }

        User user = userService.findById(id);

        protectPlatformAccount(id);

        if (status != UserStatus.ACTIVE) {
            tenantAdmins.requireUserCanBeDisabled(id);
        }

        if (status == UserStatus.PENDING) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Pending status is reserved for onboarding"
            );
        }

        if (status == UserStatus.ACTIVE &&
            (user.getPasswordHash() == null ||
             user.getPasswordHash().isBlank())) {

            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "User has no configured password"
            );
        }

        user.updateStatus(status);

        return UserResponse.from(
            repository.saveAndFlush(user)
        );
    }

    private void protectPlatformAccount(Long id) {

        Integer count = jdbc.queryForObject(
            """
            SELECT COUNT(*)
            FROM user_platform_roles
            WHERE user_id = ?
            """,
            Integer.class,
            id
        );

        if (count != null && count > 0) {

            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Platform accounts require privileged administration"
            );
        }
    }
}
