
package com.neotecx.neosign.rbac;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MembershipRoleRepository
        extends JpaRepository<MembershipRole, MembershipRoleId> {

    List<MembershipRole> findByMembershipId(Long membershipId);

    boolean existsByMembershipIdAndRoleId(
        Long membershipId,
        Long roleId
    );
}
