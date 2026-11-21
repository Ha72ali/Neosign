
package com.neotecx.neosign.rbac;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, Long> {

    boolean existsByTenant_IdAndRoleCode(
        Long tenantId,
        String roleCode
    );

    Optional<Role> findByTenant_IdAndRoleCode(
        Long tenantId,
        String roleCode
    );

    List<Role> findByTenant_Id(Long tenantId);
}
