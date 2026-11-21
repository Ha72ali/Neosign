
package com.neotecx.neosign.rbac;

import com.neotecx.neosign.tenant.Tenant;
import com.neotecx.neosign.tenant.TenantRepository;
import com.neotecx.neosign.tenant.TenantStatus;

import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RoleService {

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final TenantRepository tenantRepository;

    public RoleService(
            RoleRepository roleRepository,
            PermissionRepository permissionRepository,
            RolePermissionRepository rolePermissionRepository,
            TenantRepository tenantRepository) {

        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.tenantRepository = tenantRepository;
    }

    @Transactional
    public Role createRole(
            Long tenantId,
            String roleCode,
            String roleName,
            String description) {

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Tenant not found"
                ));

        if (tenant.getStatus() != TenantStatus.ACTIVE) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Cannot create roles for inactive tenant"
            );
        }

        String normalizedCode = roleCode.trim()
                .toUpperCase(Locale.ROOT);

        if (normalizedCode.isBlank()
                || normalizedCode.length() > 60
                || !normalizedCode.matches("[A-Z0-9_-]+")) {
            throw new IllegalArgumentException("Invalid role code");
        }

        if (roleName == null || roleName.isBlank()
                || roleName.trim().length() > 150) {
            throw new IllegalArgumentException("Invalid role name");
        }

        if (description != null && description.length() > 500) {
            throw new IllegalArgumentException("Description too long");
        }

        if (roleRepository.existsByTenant_IdAndRoleCode(
                tenantId, normalizedCode)) {

            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Role code already exists for this tenant"
            );
        }

        Role role = new Role(
            tenant,
            normalizedCode,
            roleName.trim(),
            description,
            false
        );

        return roleRepository.save(role);
    }

    @Transactional
    public void assignPermission(Long roleId, Long permissionId) {

        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Role not found"
                ));

        if (role.getTenant().getStatus() != TenantStatus.ACTIVE) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Tenant is not active"
            );
        }

        if (!permissionRepository.existsById(permissionId)) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Permission not found"
            );
        }

        if (rolePermissionRepository.existsByRoleIdAndPermissionId(
                roleId, permissionId)) {
            return;
        }

        rolePermissionRepository.save(
            new RolePermission(roleId, permissionId)
        );
    }
}
