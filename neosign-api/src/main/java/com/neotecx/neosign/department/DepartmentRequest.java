package com.neotecx.neosign.department;

import jakarta.validation.constraints.*;

public record DepartmentRequest(

    @NotBlank
    @Size(max = 50)
    @Pattern(regexp = "^[A-Za-z0-9_-]+$")
    String departmentCode,

    @NotBlank
    @Size(max = 150)
    String departmentName,

    @Size(max = 500)
    String description,

    @NotBlank
    @Pattern(regexp = "ACTIVE|INACTIVE")
    String status

) {
}
