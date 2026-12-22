
package com.neotecx.neosign.tenant;

import com.neotecx.neosign.rbac.TenantRbacProvisioningService;

import jakarta.persistence.EntityManager;

import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TenantService {

    private final TenantRepository tenantRepository;
    private final EntityManager entityManager;
    private final TenantRbacProvisioningService rbacProvisioningService;

    public TenantService(
            TenantRepository tenantRepository,
            EntityManager entityManager,
            TenantRbacProvisioningService rbacProvisioningService) {

        this.tenantRepository = tenantRepository;
        this.entityManager = entityManager;
        this.rbacProvisioningService = rbacProvisioningService;
    }

    // Create a new tenant with default RBAC roles
    @Transactional
    public TenantResponse create(CreateTenantRequest request) {

        String code = request.tenantCode()
                .trim()
                .toUpperCase(Locale.ROOT);

        String name = request.tenantName().trim();

        if (tenantRepository.existsByTenantCode(code)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Tenant code already exists"
            );
        }

        Tenant tenant = new Tenant(code, name);
        Tenant saved = tenantRepository.saveAndFlush(tenant);

        rbacProvisioningService.provisionDefaultRoles(saved);

        entityManager.refresh(saved);

        return TenantResponse.from(saved);
    }

    // Get all tenants
    @Transactional(readOnly = true)
    public List<TenantResponse> findAll() {

        return tenantRepository.findAll()
                .stream()
                .map(TenantResponse::from)
                .toList();
    }

    // Get tenant by ID
    @Transactional(readOnly = true)
    public TenantResponse findById(Long id) {

        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Tenant not found"
                ));

        return TenantResponse.from(tenant);
    }

    // Update tenant lifecycle status only
    @Transactional
    public TenantResponse updateStatus(Long id, TenantStatus status) {

        if (status == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Tenant status is required"
            );
        }

        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Tenant not found"
                ));

        tenant.updateStatus(status);

        tenantRepository.flush();
        entityManager.refresh(tenant);

        return TenantResponse.from(tenant);
    }

    // Update tenant name only
    @Transactional
    public TenantResponse update(Long id, UpdateTenantRequest request) {

        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Tenant not found"
                ));

        tenant.updateName(request.tenantName().trim());

        tenantRepository.flush();
        entityManager.refresh(tenant);

        return TenantResponse.from(tenant);
    }
}
