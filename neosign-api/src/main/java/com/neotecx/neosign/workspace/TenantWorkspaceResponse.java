package com.neotecx.neosign.workspace;

import java.util.List;

public record TenantWorkspaceResponse(
    Long tenantId,
    String tenantCode,
    String tenantName,
    Long membershipId,
    List<String> permissions
) {
}
