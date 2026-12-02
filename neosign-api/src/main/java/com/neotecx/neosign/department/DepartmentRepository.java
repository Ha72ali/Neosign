package com.neotecx.neosign.department;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentRepository
        extends JpaRepository<Department, Long> {

    List<Department> findByTenantIdOrderByDepartmentNameAsc(
        Long tenantId
    );

    Optional<Department> findByIdAndTenantId(
        Long id,
        Long tenantId
    );

    boolean existsByTenantIdAndDepartmentCode(
        Long tenantId,
        String departmentCode
    );

    boolean existsByTenantIdAndDepartmentCodeAndIdNot(
        Long tenantId,
        String departmentCode,
        Long id
    );
}
