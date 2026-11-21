
package com.neotecx.neosign.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateTenantRequest(

    @NotBlank(message = "Tenant name is required")
    @Size(max = 150)
    String tenantName,

    @NotNull(message = "Tenant status is required")
    TenantStatus status

) {}
