
package com.neotecx.neosign.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateTenantRequest(

    @NotBlank(message = "Tenant code is required")
    @Size(max = 50)
    @Pattern(
        regexp = "^[A-Za-z0-9_-]+$",
        message = "Tenant code must contain only letters, numbers, underscores or hyphens"
    )
    String tenantCode,

    @NotBlank(message = "Tenant name is required")
    @Size(max = 150)
    String tenantName

) {}
