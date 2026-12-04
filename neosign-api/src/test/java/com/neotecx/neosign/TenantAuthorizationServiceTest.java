
package com.neotecx.neosign;

import com.neotecx.neosign.membership.TenantMembershipRepository;
import com.neotecx.neosign.rbac.MembershipRoleRepository;
import com.neotecx.neosign.rbac.PermissionRepository;
import com.neotecx.neosign.rbac.RolePermissionRepository;
import com.neotecx.neosign.rbac.RoleRepository;
import com.neotecx.neosign.security.TenantAuthorizationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.neotecx.neosign.membership.MembershipStatus;
import com.neotecx.neosign.membership.TenantMembership;
import com.neotecx.neosign.rbac.MembershipRole;
import com.neotecx.neosign.rbac.Permission;
import com.neotecx.neosign.rbac.Role;
import com.neotecx.neosign.tenant.Tenant;

import java.util.List;

class TenantAuthorizationServiceTest {

    private TenantMembershipRepository membershipRepository;
    private MembershipRoleRepository membershipRoleRepository;
    private RoleRepository roleRepository;
    private RolePermissionRepository rolePermissionRepository;
    private PermissionRepository permissionRepository;

    private TenantAuthorizationService authorizationService;

    @BeforeEach
    void setUp() {

        membershipRepository =
            mock(TenantMembershipRepository.class);

        membershipRoleRepository =
            mock(MembershipRoleRepository.class);

        roleRepository =
            mock(RoleRepository.class);

        rolePermissionRepository =
            mock(RolePermissionRepository.class);

        permissionRepository =
            mock(PermissionRepository.class);

        authorizationService = new TenantAuthorizationService(
            membershipRepository,
            membershipRoleRepository,
            roleRepository,
            rolePermissionRepository,
            permissionRepository
        );
    }

    @Test
    void shouldDenyAccessWhenUserHasNoMembership() {

        when(membershipRepository.findByTenant_IdAndUser_Id(
                2L, 1L))
            .thenReturn(Optional.empty());

        ResponseStatusException exception =
            assertThrows(
                ResponseStatusException.class,
                () -> authorizationService.requirePermission(
                    1L,
                    2L,
                    "TENANT_READ"
                )
            );

        assertEquals(403, exception.getStatusCode().value());

        verify(membershipRepository)
            .findByTenant_IdAndUser_Id(2L, 1L);

        verifyNoInteractions(
            membershipRoleRepository,
            roleRepository,
            rolePermissionRepository,
            permissionRepository
        );
    }

    @Test
    void shouldDenyAccessForMissingUserId() {

        ResponseStatusException exception =
            assertThrows(
                ResponseStatusException.class,
                () -> authorizationService.requirePermission(
                    null,
                    1L,
                    "TENANT_READ"
                )
            );

        assertEquals(403, exception.getStatusCode().value());

        verifyNoInteractions(
            membershipRepository,
            membershipRoleRepository,
            roleRepository,
            rolePermissionRepository,
            permissionRepository
        );
    }

    @Test
    void shouldDenyAccessForMissingPermissionCode() {

        ResponseStatusException exception =
            assertThrows(
                ResponseStatusException.class,
                () -> authorizationService.requirePermission(
                    1L,
                    1L,
                    null
                )
            );

        assertEquals(403, exception.getStatusCode().value());

        verifyNoInteractions(
            membershipRepository,
            membershipRoleRepository,
            roleRepository,
            rolePermissionRepository,
            permissionRepository
        );
    }

    @Test
    void hasPermissionShouldReturnFalseForMissingMembership() {

        when(membershipRepository.findByTenant_IdAndUser_Id(
                2L, 1L))
            .thenReturn(Optional.empty());

        boolean result = authorizationService.hasPermission(
            1L,
            2L,
            "TENANT_READ"
        );

        assertFalse(result);
    }

@Test
void shouldAllowActiveMemberWithRequiredPermission() {

    TenantMembership membership = mock(TenantMembership.class);
    MembershipRole membershipRole = mock(MembershipRole.class);
    Role role = mock(Role.class);
    Tenant tenant = mock(Tenant.class);
    Permission permission = mock(Permission.class);

    when(membershipRepository.findByTenant_IdAndUser_Id(
            1L, 1L))
        .thenReturn(Optional.of(membership));

    when(membership.getId()).thenReturn(10L);
    when(membership.getStatus())
        .thenReturn(MembershipStatus.ACTIVE);

    Tenant activeMembershipTenant = mock(Tenant.class);

    when(activeMembershipTenant.getStatus())
        .thenReturn(com.neotecx.neosign.tenant.TenantStatus.ACTIVE);

    when(membership.getTenant())
        .thenReturn(activeMembershipTenant);

    com.neotecx.neosign.user.User activeMembershipUser =
        mock(com.neotecx.neosign.user.User.class);

    when(activeMembershipUser.getStatus())
        .thenReturn(com.neotecx.neosign.user.UserStatus.ACTIVE);

    when(membership.getUser())
        .thenReturn(activeMembershipUser);

    when(membershipRoleRepository.findByMembershipId(10L))
        .thenReturn(List.of(membershipRole));

    when(membershipRole.getTenantId()).thenReturn(1L);
    when(membershipRole.getRoleId()).thenReturn(20L);

    when(roleRepository.findById(20L))
        .thenReturn(Optional.of(role));

    when(role.getId()).thenReturn(20L);
    when(role.getTenant()).thenReturn(tenant);
    when(tenant.getId()).thenReturn(1L);

    when(permissionRepository.findByPermissionCode(
            "TENANT_READ"))
        .thenReturn(Optional.of(permission));

    when(permission.getId()).thenReturn(30L);

    when(rolePermissionRepository.existsByRoleIdAndPermissionId(
            20L, 30L))
        .thenReturn(true);

    assertDoesNotThrow(
        () -> authorizationService.requirePermission(
            1L,
            1L,
            "TENANT_READ"
        )
    );

    verify(rolePermissionRepository)
        .existsByRoleIdAndPermissionId(20L, 30L);
}

@Test
void shouldDenySuspendedTenantMembership() {

    TenantMembership membership = mock(TenantMembership.class);

    when(membershipRepository.findByTenant_IdAndUser_Id(
            1L, 1L))
        .thenReturn(Optional.of(membership));

    when(membership.getStatus())
        .thenReturn(MembershipStatus.SUSPENDED);

    ResponseStatusException exception = assertThrows(
        ResponseStatusException.class,
        () -> authorizationService.requirePermission(
            1L,
            1L,
            "TENANT_READ"
        )
    );

    assertEquals(403, exception.getStatusCode().value());

    verifyNoInteractions(
        membershipRoleRepository,
        roleRepository,
        rolePermissionRepository,
        permissionRepository
    );
}

@Test
void shouldDenyRoleAssignedToDifferentTenant() {

    TenantMembership membership = mock(TenantMembership.class);
    MembershipRole assignedRole = mock(MembershipRole.class);

    when(membershipRepository.findByTenant_IdAndUser_Id(1L, 1L))
        .thenReturn(Optional.of(membership));

    when(membership.getId()).thenReturn(10L);
    when(membership.getStatus())
        .thenReturn(MembershipStatus.ACTIVE);

    Tenant activeMembershipTenant = mock(Tenant.class);

    when(activeMembershipTenant.getStatus())
        .thenReturn(com.neotecx.neosign.tenant.TenantStatus.ACTIVE);

    when(membership.getTenant())
        .thenReturn(activeMembershipTenant);

    com.neotecx.neosign.user.User activeMembershipUser =
        mock(com.neotecx.neosign.user.User.class);

    when(activeMembershipUser.getStatus())
        .thenReturn(com.neotecx.neosign.user.UserStatus.ACTIVE);

    when(membership.getUser())
        .thenReturn(activeMembershipUser);

    when(membershipRoleRepository.findByMembershipId(10L))
        .thenReturn(List.of(assignedRole));

    // The membership is for tenant 1,
    // but this assigned role belongs to tenant 2.
    when(assignedRole.getTenantId()).thenReturn(2L);

    when(permissionRepository.findByPermissionCode("TENANT_READ"))
        .thenReturn(Optional.of(
            new Permission("TENANT_READ", "Read tenant")
        ));

    // Use a mock permission to provide a valid ID.
    Permission permission = mock(Permission.class);
    when(permission.getId()).thenReturn(30L);

    when(permissionRepository.findByPermissionCode("TENANT_READ"))
        .thenReturn(Optional.of(permission));

    ResponseStatusException exception = assertThrows(
        ResponseStatusException.class,
        () -> authorizationService.requirePermission(
            1L, 1L, "TENANT_READ"
        )
    );

    assertEquals(403, exception.getStatusCode().value());

    verifyNoInteractions(
        roleRepository,
        rolePermissionRepository
    );
}

@Test
void shouldDenyWhenRoleDoesNotHaveRequiredPermission() {

    TenantMembership membership = mock(TenantMembership.class);
    MembershipRole assignedRole = mock(MembershipRole.class);
    Role role = mock(Role.class);
    Tenant tenant = mock(Tenant.class);
    Permission permission = mock(Permission.class);

    when(membershipRepository.findByTenant_IdAndUser_Id(1L, 1L))
        .thenReturn(Optional.of(membership));

    when(membership.getId()).thenReturn(10L);
    when(membership.getStatus())
        .thenReturn(MembershipStatus.ACTIVE);

    Tenant activeMembershipTenant = mock(Tenant.class);

    when(activeMembershipTenant.getStatus())
        .thenReturn(com.neotecx.neosign.tenant.TenantStatus.ACTIVE);

    when(membership.getTenant())
        .thenReturn(activeMembershipTenant);

    com.neotecx.neosign.user.User activeMembershipUser =
        mock(com.neotecx.neosign.user.User.class);

    when(activeMembershipUser.getStatus())
        .thenReturn(com.neotecx.neosign.user.UserStatus.ACTIVE);

    when(membership.getUser())
        .thenReturn(activeMembershipUser);

    when(membershipRoleRepository.findByMembershipId(10L))
        .thenReturn(List.of(assignedRole));

    when(assignedRole.getTenantId()).thenReturn(1L);
    when(assignedRole.getRoleId()).thenReturn(20L);

    when(roleRepository.findById(20L))
        .thenReturn(Optional.of(role));

    when(role.getId()).thenReturn(20L);
    when(role.getTenant()).thenReturn(tenant);
    when(tenant.getId()).thenReturn(1L);

    when(permissionRepository.findByPermissionCode("TENANT_UPDATE"))
        .thenReturn(Optional.of(permission));

    when(permission.getId()).thenReturn(30L);

    when(rolePermissionRepository.existsByRoleIdAndPermissionId(
            20L, 30L))
        .thenReturn(false);

    ResponseStatusException exception = assertThrows(
        ResponseStatusException.class,
        () -> authorizationService.requirePermission(
            1L, 1L, "TENANT_UPDATE"
        )
    );

    assertEquals(403, exception.getStatusCode().value());

    verify(rolePermissionRepository)
        .existsByRoleIdAndPermissionId(20L, 30L);
}

@Test
void shouldDenyActiveMemberWithoutAssignedRoles() {

    TenantMembership membership = mock(TenantMembership.class);
    Permission permission = mock(Permission.class);

    when(membershipRepository.findByTenant_IdAndUser_Id(1L, 1L))
        .thenReturn(Optional.of(membership));

    when(membership.getId()).thenReturn(10L);
    when(membership.getStatus())
        .thenReturn(MembershipStatus.ACTIVE);

    Tenant activeMembershipTenant = mock(Tenant.class);

    when(activeMembershipTenant.getStatus())
        .thenReturn(com.neotecx.neosign.tenant.TenantStatus.ACTIVE);

    when(membership.getTenant())
        .thenReturn(activeMembershipTenant);

    com.neotecx.neosign.user.User activeMembershipUser =
        mock(com.neotecx.neosign.user.User.class);

    when(activeMembershipUser.getStatus())
        .thenReturn(com.neotecx.neosign.user.UserStatus.ACTIVE);

    when(membership.getUser())
        .thenReturn(activeMembershipUser);

    when(membershipRoleRepository.findByMembershipId(10L))
        .thenReturn(List.of());

    when(permissionRepository.findByPermissionCode("TENANT_READ"))
        .thenReturn(Optional.of(permission));

    when(permission.getId()).thenReturn(30L);

    ResponseStatusException exception = assertThrows(
        ResponseStatusException.class,
        () -> authorizationService.requirePermission(
            1L, 1L, "TENANT_READ"
        )
    );

    assertEquals(403, exception.getStatusCode().value());

    verifyNoInteractions(
        roleRepository,
        rolePermissionRepository
    );
}


}
