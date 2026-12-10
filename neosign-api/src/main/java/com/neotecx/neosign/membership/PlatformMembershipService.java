package com.neotecx.neosign.membership;

import com.neotecx.neosign.platform.PlatformAuthorizationService;
import com.neotecx.neosign.rbac.*;
import com.neotecx.neosign.tenant.*;
import com.neotecx.neosign.user.*;

import java.util.List;
import java.util.Objects;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PlatformMembershipService {

    private final TenantMembershipRepository memberships;
    private final TenantMembershipService membershipService;
    private final TenantRepository tenants;
    private final RoleRepository roles;
    private final MembershipRoleRepository membershipRoles;
    private final RoleAssignmentService roleAssignment;
    private final PlatformAuthorizationService authorization;
    private final TenantAdminGuard tenantAdmins;

    public PlatformMembershipService(
            TenantMembershipRepository memberships,
            TenantMembershipService membershipService,
            TenantRepository tenants,
            RoleRepository roles,
            MembershipRoleRepository membershipRoles,
            RoleAssignmentService roleAssignment,
            PlatformAuthorizationService authorization,
            TenantAdminGuard tenantAdmins) {

        this.tenantAdmins = tenantAdmins;
        this.memberships = memberships;
        this.membershipService = membershipService;
        this.tenants = tenants;
        this.roles = roles;
        this.membershipRoles = membershipRoles;
        this.roleAssignment = roleAssignment;
        this.authorization = authorization;
    }

    public record RoleResponse(
        Long id,
        String roleCode,
        String roleName
    ) {}

    public record MembershipResponse(
        Long id,
        Long tenantId,
        String tenantName,
        Long userId,
        String fullName,
        String email,
        MembershipStatus status,
        List<RoleResponse> roles
    ) {}

    @Transactional(readOnly = true)
    public List<MembershipResponse> findAll(Long tenantId) {

        authorization.requirePlatformAdmin();

        requireTenant(tenantId);

        return memberships.findByTenant_Id(tenantId)
            .stream()
            .map(this::response)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> findRoles(Long tenantId) {

        authorization.requirePlatformAdmin();

        requireTenant(tenantId);

        return roles.findByTenant_Id(tenantId)
            .stream()
            .map(this::roleResponse)
            .toList();
    }

    @Transactional
    public MembershipResponse create(
            Long tenantId,
            Long userId,
            Long roleId) {

        authorization.requirePlatformAdmin();

        requireActiveTenant(tenantId);

        requireRole(tenantId, roleId);

        TenantMembership membership =
            membershipService.inviteUser(tenantId, userId);

        if (membership.getUser().getStatus() != UserStatus.ACTIVE) {

            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "User account must be active"
            );
        }

        membership.updateStatus(MembershipStatus.ACTIVE);

        memberships.saveAndFlush(membership);

        roleAssignment.assignRole(
            membership.getId(), roleId
        );

        return response(membership);
    }

    @Transactional
    public MembershipResponse updateStatus(
            Long tenantId,
            Long membershipId,
            MembershipStatus status) {

        authorization.requirePlatformAdmin();

        TenantMembership membership =
            requireMembership(tenantId, membershipId);

        if (status == MembershipStatus.INVITED) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Invalid membership transition"
            );
        }

        if (status == MembershipStatus.ACTIVE) {

            requireActiveTenant(tenantId);

            if (membership.getUser().getStatus()
                    != UserStatus.ACTIVE) {

                throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "User account is not active"
                );
            }

            if (membership.getStatus() == MembershipStatus.REMOVED) {

                throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Removed memberships require re-onboarding"
                );
            }
        }

        if (membership.getStatus() == MembershipStatus.ACTIVE
                && status != MembershipStatus.ACTIVE
                && tenantAdmins.isActiveTenantAdmin(membershipId)) {

            tenantAdmins.requireRemainingAdmin(tenantId, List.of(membershipId));
        }

        membership.updateStatus(status);

        memberships.saveAndFlush(membership);

        if (status == MembershipStatus.REMOVED) {

            membershipRoles.deleteAll(
                membershipRoles.findByMembershipId(membershipId)
            );

            membershipRoles.flush();
        }

        return response(membership);
    }

    @Transactional
    public MembershipResponse assignRole(
            Long tenantId,
            Long membershipId,
            Long roleId) {

        authorization.requirePlatformAdmin();

        TenantMembership membership =
            requireMembership(tenantId, membershipId);

        requireRole(tenantId, roleId);

        roleAssignment.assignRole(membershipId, roleId);

        return response(membership);
    }

    @Transactional
    public MembershipResponse removeRole(
            Long tenantId,
            Long membershipId,
            Long roleId) {

        authorization.requirePlatformAdmin();

        TenantMembership membership =
            requireMembership(tenantId, membershipId);

        Role role = requireRole(tenantId, roleId);

        if ("TENANT_ADMIN".equals(role.getRoleCode())
                && tenantAdmins.isActiveTenantAdmin(membershipId)) {

            tenantAdmins.requireRemainingAdmin(tenantId, List.of(membershipId));
        }

        membershipRoles.findById(
            new MembershipRoleId(membershipId, roleId)
        ).ifPresent(membershipRoles::delete);

        membershipRoles.flush();

        return response(membership);
    }

    private Tenant requireTenant(Long tenantId) {

        return tenants.findById(tenantId)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Tenant not found"
            ));
    }

    private void requireActiveTenant(Long tenantId) {

        if (requireTenant(tenantId).getStatus()
                != TenantStatus.ACTIVE) {

            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Tenant is not active"
            );
        }
    }

    private TenantMembership requireMembership(
            Long tenantId,
            Long membershipId) {

        return memberships.findById(membershipId)
            .filter(m -> Objects.equals(
                m.getTenant().getId(), tenantId
            ))
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Membership not found"
            ));
    }

    private Role requireRole(Long tenantId, Long roleId) {

        return roles.findById(roleId)
            .filter(r -> Objects.equals(
                r.getTenant().getId(), tenantId
            ))
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Role not found"
            ));
    }

    private RoleResponse roleResponse(Role role) {

        return new RoleResponse(
            role.getId(),
            role.getRoleCode(),
            role.getRoleName()
        );
    }

    private MembershipResponse response(TenantMembership m) {

        List<RoleResponse> assigned =
            membershipRoles.findByMembershipId(m.getId())
                .stream()
                .filter(r -> Objects.equals(
                    r.getTenantId(), m.getTenant().getId()
                ))
                .map(r -> requireRole(
                    m.getTenant().getId(), r.getRoleId()
                ))
                .map(this::roleResponse)
                .toList();

        return new MembershipResponse(
            m.getId(),
            m.getTenant().getId(),
            m.getTenant().getTenantName(),
            m.getUser().getId(),
            m.getUser().getFullName(),
            m.getUser().getEmail(),
            m.getStatus(),
            assigned
        );
    }
}
