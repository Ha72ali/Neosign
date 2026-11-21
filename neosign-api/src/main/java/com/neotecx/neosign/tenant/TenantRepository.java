
package com.neotecx.neosign.tenant;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantRepository extends JpaRepository<Tenant, Long> {

    boolean existsByTenantCode(String tenantCode);
}
