
package com.neotecx.neosign.rbac;

import com.neotecx.neosign.membership.MembershipStatus;
import com.neotecx.neosign.membership.TenantMembership;
import com.neotecx.neosign.membership.TenantMembershipRepository;
import com.neotecx.neosign.tenant.TenantStatus;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RoleAssignmentService {

    private final MembershipRoleRepository membershipRoleRepository;
    private final TenantMembershipRepository membershipRepository;
    private final RoleRepository roleRepository;

    public RoleAssignmentService(
            MembershipRoleRepository membershipRoleRepository,
            TenantMembershipRepository membershipRepository,
            RoleRepository roleRepository) {

        this.membershipRoleRepository = membershipRoleRepository;
        this.membershipRepository = membershipRepository;
        this.roleRepository = roleRepository;
    }

    @Transactional
    public void assignRole(Long membershipId, Long roleId) {

        TenantMembership membership = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Membership not found"
                ));

        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Role not found"
                ));

        Long membershipTenantId = membership.getTenant().getId();
        Long roleTenantId = role.getTenant().getId();

        if (!membershipTenantId.equals(roleTenantId)) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Role and membership belong to different tenants"
            );
        }

        if (membership.getTenant().getStatus() != TenantStatus.ACTIVE) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Tenant is not active"
            );
        }

        if (membership.getStatus() != MembershipStatus.ACTIVE) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Membership must be active before assigning roles"
            );
        }

        if (membershipRoleRepository.existsByMembershipIdAndRoleId(
                membershipId, roleId)) {
            return;
        }

        membershipRoleRepository.save(
            new MembershipRole(
                membershipId,
                membershipTenantId,
                roleId
            )
        );
    }
}
