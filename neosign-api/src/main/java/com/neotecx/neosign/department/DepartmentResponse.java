package com.neotecx.neosign.department;

public record DepartmentResponse(
    Long id,
    Long tenantId,
    String departmentCode,
    String departmentName,
    String description,
    String status
) {
}
