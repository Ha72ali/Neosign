package com.neotecx.neosign.department;

import com.neotecx.neosign.security.CurrentUserService;
import com.neotecx.neosign.security.TenantAuthorizationService;

import java.util.List;
import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DepartmentService {

    private final DepartmentRepository repository;
    private final CurrentUserService currentUserService;
    private final TenantAuthorizationService authorizationService;

    public DepartmentService(
            DepartmentRepository repository,
            CurrentUserService currentUserService,
            TenantAuthorizationService authorizationService) {

        this.repository = repository;
        this.currentUserService = currentUserService;
        this.authorizationService = authorizationService;
    }

    private void authorize(Long tenantId, String permission) {

        authorizationService.requirePermission(
            currentUserService.requireCurrentUserId(),
            tenantId,
            permission
        );
    }

    @Transactional(readOnly = true)
    public List<DepartmentResponse> list(Long tenantId) {

        authorize(tenantId, "USER_READ");

        return repository
            .findByTenantIdOrderByDepartmentNameAsc(tenantId)
            .stream()
            .map(Department::toResponse)
            .toList();
    }

    @Transactional
    public DepartmentResponse create(
            Long tenantId,
            DepartmentRequest request) {

        authorize(tenantId, "TENANT_UPDATE");

        String code = normalizeCode(request.departmentCode());

        if (repository.existsByTenantIdAndDepartmentCode(
                tenantId, code)) {
            throw duplicateCode();
        }

        Department department = new Department(tenantId);

        apply(department, request, code);

        return save(department);
    }

    @Transactional
    public DepartmentResponse update(
            Long tenantId,
            Long departmentId,
            DepartmentRequest request) {

        authorize(tenantId, "TENANT_UPDATE");

        Department department = repository
            .findByIdAndTenantId(departmentId, tenantId)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Department not found"
            ));

        String code = normalizeCode(request.departmentCode());

        if (repository.existsByTenantIdAndDepartmentCodeAndIdNot(
                tenantId, code, departmentId)) {
            throw duplicateCode();
        }

        apply(department, request, code);

        return save(department);
    }

    private void apply(
            Department department,
            DepartmentRequest request,
            String code) {

        department.update(
            code,
            request.departmentName().trim(),
            request.description() == null
                ? null : request.description().trim(),
            request.status()
        );
    }

    private DepartmentResponse save(Department department) {

        try {
            return repository.saveAndFlush(department).toResponse();
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Department conflicts with existing data"
            );
        }
    }

    private String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private ResponseStatusException duplicateCode() {

        return new ResponseStatusException(
            HttpStatus.CONFLICT,
            "Department code already exists"
        );
    }
}
