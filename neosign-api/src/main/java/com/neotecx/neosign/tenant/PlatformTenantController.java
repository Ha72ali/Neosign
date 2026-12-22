
package com.neotecx.neosign.tenant;

import com.neotecx.neosign.platform.PlatformAuthorizationService;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/tenants")
public class PlatformTenantController {

    private final TenantService tenantService;
    private final PlatformAuthorizationService platformAuthorizationService;

    public PlatformTenantController(
            TenantService tenantService,
            PlatformAuthorizationService platformAuthorizationService
    ) {
        this.tenantService = tenantService;
        this.platformAuthorizationService = platformAuthorizationService;
    }

    @GetMapping("/{id}")
    public TenantResponse findById(@PathVariable Long id) {

        platformAuthorizationService.requirePlatformAdmin();

        return tenantService.findById(id);
    }

    @PatchMapping("/{id}/status")
    public TenantResponse updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTenantStatusRequest request
    ) {
        platformAuthorizationService.requirePlatformAdmin();

        return tenantService.updateStatus(id, request.status());
    }
}
