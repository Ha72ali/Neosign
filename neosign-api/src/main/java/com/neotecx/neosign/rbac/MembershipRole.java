
package com.neotecx.neosign.rbac;

import jakarta.persistence.*;

@Entity
@Table(name = "membership_roles")
@IdClass(MembershipRoleId.class)
public class MembershipRole {

    @Id
    @Column(name = "membership_id")
    private Long membershipId;

    @Id
    @Column(name = "role_id")
    private Long roleId;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    protected MembershipRole() {
    }

    public MembershipRole(
            Long membershipId,
            Long tenantId,
            Long roleId) {

        this.membershipId = membershipId;
        this.tenantId = tenantId;
        this.roleId = roleId;
    }

    public Long getMembershipId() {
        return membershipId;
    }

    public Long getRoleId() {
        return roleId;
    }

    public Long getTenantId() {
        return tenantId;
    }
}
