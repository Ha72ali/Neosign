package com.neotecx.neosign.tenant;

import jakarta.validation.constraints.NotNull;

public record UpdateTenantStatusRequest(

        @NotNull(message = "Tenant status is required")
        TenantStatus status

) {
}