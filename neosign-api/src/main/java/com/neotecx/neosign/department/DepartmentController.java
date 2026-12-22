package com.neotecx.neosign.department;

import jakarta.validation.Valid;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/workspaces/{tenantId}/departments")
public class DepartmentController {

    private final DepartmentService service;

    public DepartmentController(DepartmentService service) {
        this.service = service;
    }

    @GetMapping
    public List<DepartmentResponse> list(
            @PathVariable Long tenantId) {

        return service.list(tenantId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DepartmentResponse create(
            @PathVariable Long tenantId,
            @Valid @RequestBody DepartmentRequest request) {

        return service.create(tenantId, request);
    }

    @PutMapping("/{departmentId}")
    public DepartmentResponse update(
            @PathVariable Long tenantId,
            @PathVariable Long departmentId,
            @Valid @RequestBody DepartmentRequest request) {

        return service.update(
            tenantId,
            departmentId,
            request
        );
    }
}
