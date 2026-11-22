
package com.neotecx.neosign.platform;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlatformRoleRepository
        extends JpaRepository<PlatformRole, Long> {

    @Query(value = """
        SELECT EXISTS (
            SELECT 1
            FROM user_platform_roles upr
            JOIN platform_roles pr
                ON pr.id = upr.platform_role_id
            JOIN users u
                ON u.id = upr.user_id
            WHERE upr.user_id = :userId
              AND pr.role_code = :roleCode
              AND u.status = 'ACTIVE'
        )
        """, nativeQuery = true)
    Integer hasActivePlatformRole(
            @Param("userId") Long userId,
            @Param("roleCode") String roleCode
    );
}
