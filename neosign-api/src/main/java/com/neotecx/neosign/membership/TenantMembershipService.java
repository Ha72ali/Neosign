
package com.neotecx.neosign.membership;

import com.neotecx.neosign.tenant.Tenant;
import com.neotecx.neosign.tenant.TenantRepository;
import com.neotecx.neosign.tenant.TenantStatus;
import com.neotecx.neosign.user.User;
import com.neotecx.neosign.user.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TenantMembershipService {

    private final TenantMembershipRepository membershipRepository;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;

    public TenantMembershipService(
            TenantMembershipRepository membershipRepository,
            TenantRepository tenantRepository,
            UserRepository userRepository) {

        this.membershipRepository = membershipRepository;
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public TenantMembership inviteUser(Long tenantId, Long userId) {

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Tenant not found"
                ));

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "User not found"
                ));

        if (tenant.getStatus() != TenantStatus.ACTIVE) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Cannot invite users to an inactive tenant"
            );
        }

        if (membershipRepository.existsByTenant_IdAndUser_Id(
                tenantId, userId)) {

            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Membership already exists"
            );
        }

        TenantMembership membership = new TenantMembership(tenant, user);

        return membershipRepository.save(membership);
    }
}
