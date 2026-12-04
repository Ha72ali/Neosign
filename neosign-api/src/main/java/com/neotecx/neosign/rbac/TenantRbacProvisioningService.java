
package com.neotecx.neosign.rbac;

import com.neotecx.neosign.tenant.Tenant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantRbacProvisioningService {

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final RolePermissionRepository rolePermissionRepository;

    private static final Map<String, List<String>> DEFAULT_ROLES =
        createDefaultRoles();

    public TenantRbacProvisioningService(
            RoleRepository roleRepository,
            PermissionRepository permissionRepository,
            RolePermissionRepository rolePermissionRepository) {

        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.rolePermissionRepository = rolePermissionRepository;
    }

    private static Map<String, List<String>> createDefaultRoles() {

        Map<String, List<String>> roles = new LinkedHashMap<>();

        roles.put("TENANT_ADMIN", List.of(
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
        ));

        roles.put("MANAGER", List.of(
            "USER_READ",
            "DOCUMENT_CREATE",
            "DOCUMENT_READ",
            "DOCUMENT_MANAGE",
            "SIGNING_REQUEST_CREATE",
            "SIGNING_REQUEST_READ"
        ));

        roles.put("SIGNER", List.of(
            "DOCUMENT_READ",
            "SIGNING_REQUEST_READ"
        ));

        roles.put("VIEWER", List.of(
            "DOCUMENT_READ",
            "SIGNING_REQUEST_READ"
        ));

        return Map.copyOf(roles);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void provisionDefaultRoles(Tenant tenant) {

        if (tenant == null || tenant.getId() == null) {
            throw new IllegalArgumentException(
                "Tenant must be saved before RBAC provisioning"
            );
        }

        Map<String, String> roleNames = Map.of(
            "TENANT_ADMIN", "Tenant Administrator",
            "MANAGER", "Manager",
            "SIGNER", "Signer",
            "VIEWER", "Viewer"
        );

        Map<String, String> roleDescriptions = Map.of(
            "TENANT_ADMIN",
            "Manages tenant configuration, users and roles",

            "MANAGER",
            "Manages documents and signing requests",

            "SIGNER",
            "Participates in permitted signing workflows",

            "VIEWER",
            "Views permitted documents and signing requests"
        );

        for (Map.Entry<String, List<String>> entry
                : DEFAULT_ROLES.entrySet()) {

            String roleCode = entry.getKey();

            Role role = roleRepository
                .findByTenant_IdAndRoleCode(tenant.getId(), roleCode)
                .orElseGet(() -> roleRepository.save(
                    new Role(
                        tenant,
                        roleCode,
                        roleNames.get(roleCode),
                        roleDescriptions.get(roleCode),
                        true
                    )
                ));

            for (String permissionCode : entry.getValue()) {

                Permission permission = permissionRepository
                    .findByPermissionCode(permissionCode)
                    .orElseThrow(() -> new IllegalStateException(
                        "Missing RBAC permission: " + permissionCode
                    ));

                if (!rolePermissionRepository
                        .existsByRoleIdAndPermissionId(
                            role.getId(),
                            permission.getId())) {

                    rolePermissionRepository.save(
                        new RolePermission(
                            role.getId(),
                            permission.getId()
                        )
                    );
                }
            }
        }
    }
}
