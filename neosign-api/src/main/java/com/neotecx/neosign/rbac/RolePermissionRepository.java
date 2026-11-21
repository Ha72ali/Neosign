
package com.neotecx.neosign.rbac;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RolePermissionRepository
        extends JpaRepository<RolePermission, RolePermissionId> {

    List<RolePermission> findByRoleId(Long roleId);

    boolean existsByRoleIdAndPermissionId(
        Long roleId,
        Long permissionId
    );
}
