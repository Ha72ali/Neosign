package com.neotecx.neosign.department;

import jakarta.persistence.*;

@Entity
@Table(name = "departments")
public class Department {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "department_code", nullable = false, length = 50)
    private String departmentCode;

    @Column(name = "department_name", nullable = false, length = 150)
    private String departmentName;

    @Column(length = 500)
    private String description;

    @Column(nullable = false, length = 20)
    private String status;

    protected Department() {
    }

    public Department(Long tenantId) {
        this.tenantId = tenantId;
    }

    public void update(
            String code,
            String name,
            String description,
            String status) {

        this.departmentCode = code;
        this.departmentName = name;
        this.description = description;
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public DepartmentResponse toResponse() {

        return new DepartmentResponse(
            id,
            tenantId,
            departmentCode,
            departmentName,
            description,
            status
        );
    }
}
