
package com.neotecx.neosign.appinfo;

import jakarta.persistence.*;

@Entity
@Table(name = "app_info")
public class AppInfo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "app_name", nullable = false)
    private String appName;

    @Column(name = "app_version", nullable = false)
    private String appVersion;

    @Column(nullable = false)
    private String status;

    protected AppInfo() {
    }

    public Long getId() {
        return id;
    }

    public String getAppName() {
        return appName;
    }

    public String getAppVersion() {
        return appVersion;
    }

    public String getStatus() {
        return status;
    }
}
