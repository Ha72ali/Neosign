
package com.neotecx.neosign.tenant;

import java.time.Instant;

public record TenantResponse(
    Long id,
    String tenantCode,
    String tenantName,
    TenantStatus status,
    Instant createdAt,
    Instant updatedAt
) {
    public static TenantResponse from(Tenant tenant) {
        return new TenantResponse(
            tenant.getId(),
            tenant.getTenantCode(),
            tenant.getTenantName(),
            tenant.getStatus(),
            tenant.getCreatedAt(),
            tenant.getUpdatedAt()
        );
    }
}
