
package com.neotecx.neosign.tenant;

import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.platform.PlatformAuthorizationService;
import com.neotecx.neosign.security.TenantAuthorizationService;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/v1/tenants")
public class TenantController {

    private final TenantService tenantService;
    private final PlatformAuthorizationService platformAuthorizationService;
    private final TenantAuthorizationService tenantAuthorizationService;
    private final CurrentUserService currentUserService;

    public TenantController(
            TenantService tenantService,
            PlatformAuthorizationService platformAuthorizationService,
            TenantAuthorizationService tenantAuthorizationService,
            CurrentUserService currentUserService) {

        this.tenantService = tenantService;
        this.platformAuthorizationService = platformAuthorizationService;
        this.tenantAuthorizationService = tenantAuthorizationService;
        this.currentUserService = currentUserService;
    }

    // Only platform administrators can create tenants.
    @PostMapping
    public ResponseEntity<TenantResponse> create(
            @Valid @RequestBody CreateTenantRequest request) {

        platformAuthorizationService.requirePlatformAdmin();

        TenantResponse response = tenantService.create(request);

        return ResponseEntity
                .created(Objects.requireNonNull(URI.create("/api/v1/tenants/" + response.id())))
                .body(response);
    }

    // Only platform administrators can list all tenants.
    @GetMapping
    public List<TenantResponse> findAll() {

        platformAuthorizationService.requirePlatformAdmin();

        return tenantService.findAll();
    }

    // Users require TENANT_READ for the requested tenant.
    @GetMapping("/{id}")
    public TenantResponse findById(@PathVariable Long id) {

        Long userId = currentUserService.requireCurrentUserId();

        tenantAuthorizationService.requirePermission(
                userId,
                id,
                "TENANT_READ"
        );

        return tenantService.findById(id);
    }

    // Users require TENANT_UPDATE for the requested tenant.
    @PutMapping("/{id}")
    public TenantResponse update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTenantRequest request) {

        Long userId = currentUserService.requireCurrentUserId();

        tenantAuthorizationService.requirePermission(
                userId,
                id,
                "TENANT_UPDATE"
        );

        return tenantService.update(id, request);
    }
}
