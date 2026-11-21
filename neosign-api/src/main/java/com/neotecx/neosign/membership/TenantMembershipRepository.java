
package com.neotecx.neosign.membership;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantMembershipRepository
        extends JpaRepository<TenantMembership, Long> {

    boolean existsByTenant_IdAndUser_Id(Long tenantId, Long userId);

    Optional<TenantMembership> findByTenant_IdAndUser_Id(
        Long tenantId,
        Long userId
    );

    List<TenantMembership> findByTenant_Id(Long tenantId);

    List<TenantMembership> findByUser_Id(Long userId);
}
