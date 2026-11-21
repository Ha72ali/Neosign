
package com.neotecx.neosign.tenant;

import jakarta.validation.Valid;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenants")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    public ResponseEntity<TenantResponse> create(
            @Valid @RequestBody CreateTenantRequest request) {

        TenantResponse response = tenantService.create(request);

        return ResponseEntity
                .created(URI.create("/api/v1/tenants/" + response.id()))
                .body(response);
    }

    @GetMapping
    public List<TenantResponse> findAll() {
        return tenantService.findAll();
    }

    @GetMapping("/{id}")
    public TenantResponse findById(@PathVariable Long id) {
        return tenantService.findById(id);
    }

    @PutMapping("/{id}")
    public TenantResponse update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTenantRequest request) {

        return tenantService.update(id, request);
    }
}
