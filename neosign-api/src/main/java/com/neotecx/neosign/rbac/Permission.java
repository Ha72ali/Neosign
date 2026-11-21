
package com.neotecx.neosign.rbac;

import jakarta.persistence.*;

@Entity
@Table(name = "permissions")
public class Permission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(
        name = "permission_code",
        nullable = false,
        unique = true,
        length = 100
    )
    private String permissionCode;

    @Column(name = "description", length = 255)
    private String description;

    protected Permission() {
    }

    public Permission(String permissionCode, String description) {
        this.permissionCode = permissionCode;
        this.description = description;
    }

    public Long getId() {
        return id;
    }

    public String getPermissionCode() {
        return permissionCode;
    }

    public String getDescription() {
        return description;
    }
}
