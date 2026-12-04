package com.neotecx.neosign.workspace;

import com.neotecx.neosign.membership.MembershipStatus;
import com.neotecx.neosign.membership.TenantMembership;
import com.neotecx.neosign.membership.TenantMembershipRepository;
import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.security.TenantAuthorizationService;
import com.neotecx.neosign.tenant.TenantStatus;
import com.neotecx.neosign.user.UserStatus;

import java.util.List;
import java.util.Comparator;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class TenantWorkspaceService {

    private static final List<String> PERMISSIONS = List.of(
        "TENANT_READ",
        "TENANT_UPDATE",
        "USER_READ",
        "USER_INVITE",
        "USER_MANAGE",
        "ROLE_READ",
        "ROLE_MANAGE",
        "DOCUMENT_CREATE",
        "DOCUMENT_READ",
        "DOCUMENT_MANAGE",
        "SIGNING_REQUEST_CREATE",
        "SIGNING_REQUEST_READ",
        "WEBHOOK_READ",
        "WEBHOOK_MANAGE",
        "EMAIL_DELIVERY_READ",
        "EMAIL_DELIVERY_MANAGE"
    );

    private final CurrentUserService currentUserService;
    private final TenantMembershipRepository membershipRepository;
    private final TenantAuthorizationService authorizationService;

    public TenantWorkspaceService(
            CurrentUserService currentUserService,
            TenantMembershipRepository membershipRepository,
            TenantAuthorizationService authorizationService) {

        this.currentUserService = currentUserService;
        this.membershipRepository = membershipRepository;
        this.authorizationService = authorizationService;
    }

    public List<TenantWorkspaceResponse> listWorkspaces() {

        Long userId = currentUserService.requireCurrentUserId();

        return membershipRepository.findByUser_Id(userId)
            .stream()
            .filter(this::isActive)
            .map(membership -> toResponse(userId, membership))
            .sorted(Comparator.comparing(
                TenantWorkspaceResponse::tenantName
            ))
            .toList();
    }

    public TenantWorkspaceResponse getWorkspace(Long tenantId) {

        Long userId = currentUserService.requireCurrentUserId();

        TenantMembership membership = membershipRepository
            .findByTenant_IdAndUser_Id(tenantId, userId)
            .filter(this::isActive)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Tenant workspace access denied"
            ));

        return toResponse(userId, membership);
    }

    private boolean isActive(TenantMembership membership) {

        return membership.getStatus() == MembershipStatus.ACTIVE
            && membership.getTenant().getStatus() == TenantStatus.ACTIVE
            && membership.getUser().getStatus() == UserStatus.ACTIVE;
    }

    private TenantWorkspaceResponse toResponse(
            Long userId,
            TenantMembership membership) {

        Long tenantId = membership.getTenant().getId();

        List<String> permissions = PERMISSIONS.stream()
            .filter(permission ->
                authorizationService.hasPermission(
                    userId, tenantId, permission
                )
            )
            .toList();

        return new TenantWorkspaceResponse(
            tenantId,
            membership.getTenant().getTenantCode(),
            membership.getTenant().getTenantName(),
            membership.getId(),
            permissions
        );
    }
}
