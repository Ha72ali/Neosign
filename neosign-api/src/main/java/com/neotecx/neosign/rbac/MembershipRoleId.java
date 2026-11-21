
package com.neotecx.neosign.rbac;

import java.io.Serializable;
import java.util.Objects;

public class MembershipRoleId implements Serializable {

    private Long membershipId;
    private Long roleId;

    public MembershipRoleId() {
    }

    public MembershipRoleId(Long membershipId, Long roleId) {
        this.membershipId = membershipId;
        this.roleId = roleId;
    }

    public Long getMembershipId() {
        return membershipId;
    }

    public void setMembershipId(Long membershipId) {
        this.membershipId = membershipId;
    }

    public Long getRoleId() {
        return roleId;
    }

    public void setRoleId(Long roleId) {
        this.roleId = roleId;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof MembershipRoleId other)) return false;

        return Objects.equals(membershipId, other.membershipId)
            && Objects.equals(roleId, other.roleId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(membershipId, roleId);
    }
}
