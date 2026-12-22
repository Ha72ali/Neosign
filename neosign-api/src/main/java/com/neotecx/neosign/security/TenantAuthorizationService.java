
package com.neotecx.neosign.security;

import com.neotecx.neosign.membership.MembershipStatus;
import com.neotecx.neosign.membership.TenantMembership;
import com.neotecx.neosign.membership.TenantMembershipRepository;

import com.neotecx.neosign.rbac.MembershipRole;
import com.neotecx.neosign.rbac.MembershipRoleRepository;
import com.neotecx.neosign.rbac.PermissionRepository;
import com.neotecx.neosign.rbac.Role;
import com.neotecx.neosign.rbac.RolePermissionRepository;
import com.neotecx.neosign.rbac.RoleRepository;

import java.util.List;
import java.util.Objects;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TenantAuthorizationService {

    private final TenantMembershipRepository membershipRepository;
    private final MembershipRoleRepository membershipRoleRepository;
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionRepository permissionRepository;

    public TenantAuthorizationService(
            TenantMembershipRepository membershipRepository,
            MembershipRoleRepository membershipRoleRepository,
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            PermissionRepository permissionRepository) {

        this.membershipRepository = membershipRepository;
        this.membershipRoleRepository = membershipRoleRepository;
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.permissionRepository = permissionRepository;
    }

    @Transactional(readOnly = true)
    public void requirePermission(
            Long userId,
            Long tenantId,
            String permissionCode) {

        if (userId == null
                || tenantId == null
                || permissionCode == null
                || permissionCode.isBlank()) {
            denyAccess();
        }

        TenantMembership membership = membershipRepository
            .findByTenant_IdAndUser_Id(tenantId, userId)
            .orElseThrow(this::accessDenied);

        if (membership.getStatus() != MembershipStatus.ACTIVE
                || membership.getTenant().getStatus()
                    != com.neotecx.neosign.tenant.TenantStatus.ACTIVE
                || membership.getUser().getStatus()
                    != com.neotecx.neosign.user.UserStatus.ACTIVE) {
            denyAccess();
        }

        List<MembershipRole> assignedRoles =
            membershipRoleRepository.findByMembershipId(
                membership.getId()
            );

        Long requiredPermissionId = permissionRepository
            .findByPermissionCode(permissionCode)
            .orElseThrow(this::accessDenied)
            .getId();

        for (MembershipRole assignedRole : assignedRoles) {

            if (!Objects.equals(
                    assignedRole.getTenantId(),
                    tenantId)) {
                continue;
            }

            Role role = roleRepository
                .findById(assignedRole.getRoleId())
                .orElse(null);

            if (role == null
                    || !Objects.equals(
                        role.getTenant().getId(),
                        tenantId)) {
                continue;
            }

            boolean permitted = rolePermissionRepository
                .existsByRoleIdAndPermissionId(
                    Objects.requireNonNull(role.getId()),
                    Objects.requireNonNull(requiredPermissionId)
                );

            if (permitted) {
                return;
            }
        }

        denyAccess();
    }

    @Transactional(readOnly = true)
    public boolean hasPermission(
            Long userId,
            Long tenantId,
            String permissionCode) {

        try {
            requirePermission(userId, tenantId, permissionCode);
            return true;
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode().value() == 403) {
                return false;
            }
            throw exception;
        }
    }

    private ResponseStatusException accessDenied() {
        return new ResponseStatusException(
            HttpStatus.FORBIDDEN,
            "Tenant access denied"
        );
    }

    private void denyAccess() {
        throw accessDenied();
    }
}

